package com.dlmaster.app

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast

/** شفافة: لما تتفتح من الفقاعة بتقرا الـ Clipboard (مسموح لأنها واخدة فوكس) وتفتح الجودات */
class ClipboardActivity : Activity() {
    private var handled = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()
        val url = extractUrl(text)
        if (url == null) {
            Toast.makeText(this, "انسخ لينك الأول", Toast.LENGTH_SHORT).show()
        } else {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra("url", url)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        finish()
    }
}
