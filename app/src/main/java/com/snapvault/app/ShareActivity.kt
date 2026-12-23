package com.snapvault.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snapvault.app.core.theme.SnapVaultTheme
import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.DownloadEntity
import com.snapvault.app.data.db.DownloadStatus
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.prefs.Settings
import com.snapvault.app.download.DownloadService
import com.snapvault.app.extract.ExtractorRegistry
import com.snapvault.app.extract.MediaInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A short-lived, translucent share target. The download belongs to the service, not this activity. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = Format.firstUrl(intent?.getStringExtra(Intent.EXTRA_TEXT))
        setContent {
            val app = application as SnapVaultApp
            val settings by app.container.settings.settings.collectAsState(initial = Settings())
            SnapVaultTheme(settings.theme) { ShareContent(link) { finish() } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareContent(link: String?, close: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val app = ctx.applicationContext as SnapVaultApp
    var info by remember { mutableStateOf<MediaInfo?>(null) }
    var busy by remember { mutableStateOf(true) }
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingStart
        pendingStart = null
        if (granted) action?.invoke() else error = "Storage permission is needed to save downloads on Android 8 and 9."
    }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(link, attempt) {
        busy = true
        error = null
        info = null
        if (link == null) { error = "No web link was found in the shared text."; busy = false }
        else try {
            val result = ExtractorRegistry(ctx.applicationContext).extract(link)
            if (result.formats.isEmpty()) error = "No downloadable formats were found for this link." else info = result
        }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Unable to find media at this link." }
        finally { busy = false }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Save with Viora", style = MaterialTheme.typography.headlineSmall)
            when {
                busy -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Finding available formats…") }
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Text("You can retry or close this sheet and continue watching.")
                    if (link != null) OutlinedButton(onClick = { attempt++ }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                }
                info != null -> {
                    val media = info!!
                    Text(media.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text(if (starting) "Starting download…" else "Choose an available format. Unknown sizes are shown as such.", style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val groups = listOf(MediaKind.VIDEO to "Video", MediaKind.AUDIO to "Audio", MediaKind.IMAGE to "Images")
                        groups.forEach { (kind, name) ->
                            val formats = media.formats.filter { it.kind == kind }
                            if (formats.isNotEmpty()) {
                                item { Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)) }
                                items(formats) { format ->
                                    OutlinedButton(enabled = !starting, modifier = Modifier.fillMaxWidth(), onClick = {
                                        val begin: () -> Unit = {
                                        starting = true
                                        scope.launch {
                                            try {
                                                val ext = format.ext.replace(Regex("[^a-zA-Z0-9]"), "").take(5).ifBlank { "bin" }
                                                val file = Format.sanitizeFileName(media.title) + "_" + System.currentTimeMillis() + "." + ext
                                                val entry = DownloadEntity(title = media.title, sourceUrl = if (format.engineSelector != null) media.pageUrl else format.url, sourceSite = media.source, originalPageUrl = media.pageUrl,
                                                    kind = format.kind, status = DownloadStatus.QUEUED, formatLabel = format.label + if (format.kind == MediaKind.VIDEO && !format.hasAudio) " · no audio" else "",
                                                    fileName = file, isHls = format.isHls, requestHeaders = JSONObject(format.headers).toString(), engineSelector = format.engineSelector, convertMp3 = format.convertMp3)
                                                val id = withContext(Dispatchers.IO) { app.container.recovery.await(); app.container.database.downloadDao().insert(entry) }
                                                try { DownloadService.enqueue(ctx, id) }
                                                catch (e: Exception) { withContext(Dispatchers.IO) { app.container.database.downloadDao().updateStatus(id, DownloadStatus.FAILED, e.message) }; throw e }
                                                close()
                                            } catch (e: Exception) { error = "Could not start the download: ${e.message}"; starting = false }
                                        }
                                        }
                                        if (Build.VERSION.SDK_INT <= 28 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                                            pendingStart = begin
                                            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                        } else begin()
                                    }) {
                                        val size = format.sizeBytes?.let { Format.bytes(it) } ?: "size unknown"
                                        Text("${format.label} · ${format.ext.uppercase()} · $size${if (!format.hasAudio) " · no sound" else ""}")
                                    }
                                }
                            }
                        }
                    }
                    Text("MP3 is converted after downloading; its final size is unknown.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = close, enabled = !starting) { Text("Close") }
                TextButton(onClick = {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); close()
                }, enabled = !starting) { Text("Open SnapVault") }
            }
        }
    }
}
