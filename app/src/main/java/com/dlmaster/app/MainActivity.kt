package com.dlmaster.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainVm : ViewModel() {
    var url by mutableStateOf("")
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var info by mutableStateOf<Analyzed?>(null)

    fun analyze() {
        val u = extractUrl(url) ?: run { error = "اللينك مش صحيح"; return }
        url = u
        loading = true; error = null; info = null
        viewModelScope.launch {
            try {
                App.ready.await()
                info = withContext(Dispatchers.IO) { Analyzer.analyze(u) }
            } catch (e: Exception) {
                error = e.message?.take(300) ?: "فشل التحليل"
            } finally { loading = false }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val vm: MainVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                        background = androidx.compose.ui.graphics.Color(0xFF0B1220),
                        surface = androidx.compose.ui.graphics.Color(0xFF131C2E)
                    )
                ) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Screen(vm, ::toggleBubble)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        val u = i.getStringExtra("url")
            ?: if (i.action == Intent.ACTION_SEND) extractUrl(i.getStringExtra(Intent.EXTRA_TEXT)) else null
        if (u != null) { vm.url = u; vm.analyze() }
    }

    private fun toggleBubble(on: Boolean) {
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                return
            }
            startForegroundService(Intent(this, BubbleService::class.java))
        } else stopService(Intent(this, BubbleService::class.java))
    }
}

@Composable
fun Screen(vm: MainVm, onBubble: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val downloads by Repo.items.collectAsState()
    var bubbleOn by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("DL Master", style = MaterialTheme.typography.headlineMedium)
            Text("نزّل أي فيديو أو صوت بالجودة اللي تختارها", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vm.url, onValueChange = { vm.url = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("الصق لينك الفيديو هنا") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.analyze() }, enabled = !vm.loading) { Text("تحليل") }
                        OutlinedButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                            extractUrl(t)?.let { vm.url = it; vm.analyze() }
                        }) { Text("لصق + تحليل") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("الفقاعة العايمة", Modifier.weight(1f))
                        Switch(checked = bubbleOn, onCheckedChange = { bubbleOn = it; onBubble(it) })
                    }
                }
            }
        }
        if (vm.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        vm.error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }

        vm.info?.let { info ->
            item {
                Text(info.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (info.durationSec > 0) {
                    Text("المدة: ${info.durationSec / 60}:${"%02d".format(info.durationSec % 60)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(info.options) { opt ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(opt.label, style = MaterialTheme.typography.titleMedium)
                            Text(fmtSize(opt.sizeBytes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = { DownloadService.start(ctx, vm.url, info.title, opt) }) { Text("تنزيل") }
                    }
                }
            }
        }

        if (downloads.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("التنزيلات", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { Repo.clearFinished() }) { Text("مسح المكتمل") }
                }
            }
            items(downloads, key = { it.id }) { d -> DownloadCard(d) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun DownloadCard(d: DownloadItem) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val status = when (d.status) {
                        Status.RUNNING -> "${d.label} • ${(d.progress * 100).toInt()}%" +
                                if (d.etaSec > 0) " • باقي ${d.etaSec}ث" else ""
                        Status.DONE -> "${d.label} • تم الحفظ في Downloads/DLMaster"
                        Status.FAILED -> "فشل: ${d.error ?: ""}"
                        Status.CANCELED -> "اتلغى"
                    }
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (d.status == Status.RUNNING) {
                    TextButton(onClick = { DownloadService.cancel(d.id) }) { Text("إلغاء") }
                }
            }
            if (d.status == Status.RUNNING) {
                LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
