package com.dlmaster.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class Status { RUNNING, DONE, FAILED, CANCELED }

data class DownloadItem(
    val id: String,
    val title: String,
    val label: String,
    val progress: Float = 0f,
    val etaSec: Long = 0,
    val status: Status = Status.RUNNING,
    val error: String? = null
)

/** خيار جودة واحد: فيديو بارتفاع معين أو صوت بصيغة معينة */
data class QualityOption(
    val label: String,
    val height: Int,          // 0 لو صوت
    val audioFmt: String?,    // "m4a" / "mp3" أو null للفيديو
    val sizeBytes: Long?
)

data class Analyzed(val title: String, val durationSec: Long, val options: List<QualityOption>)

object Repo {
    val items = MutableStateFlow<List<DownloadItem>>(emptyList())

    fun put(i: DownloadItem) = items.update { l ->
        if (l.any { it.id == i.id }) l.map { if (it.id == i.id) i else it } else listOf(i) + l
    }

    fun get(id: String) = items.value.firstOrNull { it.id == id }
    fun clearFinished() = items.update { l -> l.filter { it.status == Status.RUNNING } }
}

fun extractUrl(text: String?): String? =
    text?.let { Regex("https?://\\S+").find(it)?.value }

fun fmtSize(b: Long?): String = when {
    b == null || b <= 0 -> "حجم غير معروف"
    b >= (1L shl 30) -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
    else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
}
