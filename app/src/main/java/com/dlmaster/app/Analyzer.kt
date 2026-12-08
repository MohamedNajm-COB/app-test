package com.dlmaster.app

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat

object Analyzer {

    private fun size(f: VideoFormat): Long? =
        f.fileSize.takeIf { it > 0 } ?: f.fileSizeApproximate.takeIf { it > 0 }

    private fun hasV(f: VideoFormat) = !f.vcodec.isNullOrEmpty() && f.vcodec != "none"
    private fun hasA(f: VideoFormat) = !f.acodec.isNullOrEmpty() && f.acodec != "none"

    fun analyze(url: String): Analyzed {
        val req = YoutubeDLRequest(url)
        req.addOption("--no-playlist")
        val info = YoutubeDL.getInstance().getInfo(req)
        val fmts: List<VideoFormat> = info.formats ?: emptyList()

        val videoOnly = fmts.filter { hasV(it) && !hasA(it) }
        val progressive = fmts.filter { hasV(it) && hasA(it) }
        val audioOnly = fmts.filter { hasA(it) && !hasV(it) }

        val bestAudio = audioOnly.maxByOrNull { it.tbr }
        val audioSize = bestAudio?.let { size(it) }

        val heights = (videoOnly + progressive).map { it.height }.filter { it > 0 }
            .distinct().sortedDescending()

        val options = mutableListOf<QualityOption>()
        for (h in heights) {
            val v = videoOnly.filter { it.height == h }.maxByOrNull { it.tbr }
            val p = progressive.filter { it.height == h }.maxByOrNull { it.tbr }
            val total: Long? = when {
                v != null -> size(v)?.let { it + (audioSize ?: 0L) }
                p != null -> size(p)
                else -> null
            }
            options += QualityOption("${h}p", h, null, total)
        }
        options += QualityOption("صوت فقط M4A", 0, "m4a", audioSize)
        options += QualityOption("صوت فقط MP3", 0, "mp3", audioSize)

        return Analyzed(info.title ?: "بدون عنوان", (info.duration).toLong(), options)
    }
}
