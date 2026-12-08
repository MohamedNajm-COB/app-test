package com.dlmaster.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "التنزيلات", NotificationManager.IMPORTANCE_LOW)
        )
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
                ready.complete(true)
            } catch (e: Exception) {
                ready.completeExceptionally(e)
                return@launch
            }
            // تحديث yt-dlp (المواقع بتغير حاجات كتير، فالتحديث مهم)
            try { YoutubeDL.getInstance().updateYoutubeDL(this@App) } catch (_: Exception) {}
        }
    }

    companion object {
        const val CHANNEL = "downloads"
        val ready = CompletableDeferred<Boolean>()
    }
}
