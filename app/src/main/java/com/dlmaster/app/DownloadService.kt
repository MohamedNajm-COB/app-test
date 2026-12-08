package com.dlmaster.app

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var active = 0

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotif("جاري التجهيز..."),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        val url = intent?.getStringExtra("url")
        if (url == null) { stopSelf(); return START_NOT_STICKY }
        val title = intent.getStringExtra("title") ?: "تحميل"
        val label = intent.getStringExtra("label") ?: ""
        val height = intent.getIntExtra("height", 0)
        val audio = intent.getStringExtra("audio")
        startDownload(url, title, label, height, audio)
        return START_NOT_STICKY
    }

    private fun startDownload(url: String, title: String, label: String, height: Int, audio: String?) {
        val id = UUID.randomUUID().toString()
        Repo.put(DownloadItem(id, title, label))
        active++
        scope.launch {
            val tmp = File(cacheDir, "dl/$id").apply { mkdirs() }
            try {
                App.ready.await()
                val req = YoutubeDLRequest(url)
                req.addOption("--no-playlist")
                req.addOption("--no-mtime")
                req.addOption("-o", "${tmp.absolutePath}/%(title).80s.%(ext)s")
                if (audio != null) {
                    req.addOption("-f", "ba/b")
                    req.addOption("-x")
                    req.addOption("--audio-format", audio)
                    req.addOption("--audio-quality", "0")
                } else {
                    req.addOption(
                        "-f",
                        "bv*[height<=$height][ext=mp4]+ba[ext=m4a]/bv*[height<=$height]+ba/b[height<=$height]/b"
                    )
                    req.addOption("--merge-output-format", "mp4")
                }
                YoutubeDL.getInstance().execute(req, id) { progress, eta, _ ->
                    val cur = Repo.get(id)
                    if (cur != null && cur.status == Status.RUNNING) {
                        Repo.put(cur.copy(progress = progress.coerceIn(0f, 100f) / 100f, etaSec = eta))
                        updateNotif()
                    }
                }
                val out = tmp.listFiles()
                    ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                    ?.maxByOrNull { it.length() }
                    ?: throw IllegalStateException("الملف مش موجود بعد التحميل")
                saveToDownloads(out)
                Repo.get(id)?.let { Repo.put(it.copy(progress = 1f, status = Status.DONE)) }
            } catch (e: Exception) {
                val cur = Repo.get(id)
                if (cur != null && cur.status != Status.CANCELED) {
                    Repo.put(cur.copy(status = Status.FAILED, error = e.message?.take(200)))
                }
            } finally {
                tmp.deleteRecursively()
                active--
                updateNotif()
                if (active <= 0) stopSelf()
            }
        }
    }

    private fun saveToDownloads(f: File) {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension)
            ?: "application/octet-stream"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DLMaster")
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("مقدرش يحفظ في Downloads")
        contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    }

    private fun buildNotif(text: String, progress: Int? = null): Notification {
        val b = NotificationCompat.Builder(this, App.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("DL Master")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (progress != null) b.setProgress(100, progress, false)
        return b.build()
    }

    private fun updateNotif() {
        val running = Repo.items.value.filter { it.status == Status.RUNNING }
        if (running.isEmpty()) return
        val avg = (running.map { it.progress }.average() * 100).toInt()
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotif("${running.size} تنزيل شغال", avg))
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val NOTIF_ID = 1

        fun start(ctx: Context, url: String, title: String, opt: QualityOption) {
            val i = Intent(ctx, DownloadService::class.java)
                .putExtra("url", url).putExtra("title", title)
                .putExtra("label", opt.label).putExtra("height", opt.height)
                .putExtra("audio", opt.audioFmt)
            ctx.startForegroundService(i)
        }

        fun cancel(id: String) {
            Repo.get(id)?.let { Repo.put(it.copy(status = Status.CANCELED)) }
            try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Exception) {}
        }
    }
}
