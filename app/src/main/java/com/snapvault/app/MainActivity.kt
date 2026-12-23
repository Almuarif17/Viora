package com.snapvault.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.snapvault.app.core.theme.SnapVaultTheme
import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.*
import com.snapvault.app.download.DownloadService
import com.snapvault.app.extract.*
import com.yausername.youtubedl_android.YoutubeDL
import com.snapvault.app.update.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf("")
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        takeShare(intent)
        val required = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT <= 28) required.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (required.isNotEmpty()) permissions.launch(required.toTypedArray())
        setContent {
            val app = application as SnapVaultApp
            val selected by app.container.settings.settings.collectAsState(initial = com.snapvault.app.data.prefs.Settings())
            SnapVaultTheme(selection = selected.theme) { MainScreen(shared) }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); takeShare(intent) }
    private fun takeShare(intent: Intent?) { shared = Format.firstUrl(intent?.getStringExtra(Intent.EXTRA_TEXT)) ?: "" }
}

@Composable
fun MainScreen(shared: String) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as SnapVaultApp
    val scope = rememberCoroutineScope()
    val downloads by app.container.database.downloadDao().observeAll().collectAsState(initial = emptyList())
    val settings by app.container.settings.settings.collectAsState(initial = com.snapvault.app.data.prefs.Settings())
    var url by remember { mutableStateOf("") }
    var browserPage by remember { mutableStateOf("https://www.youtube.com") }
    var showBookmarks by remember { mutableStateOf(false) }
    var repo by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf<MediaInfo?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateRelease?>(null) }
    var updateFile by remember { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(shared) { if (shared.isNotBlank()) { url = shared; tab = 0 } }
    LaunchedEffect(settings.githubRepo) { repo = settings.githubRepo }
    LaunchedEffect(Unit) {
        val s = app.container.settings.settings.first()
        if (s.autoCheckUpdates) {
            update = runCatching { UpdateChecker.check(s.githubRepo) }.getOrNull()
        }
    }
    fun findMedia() {
        val link = Format.firstUrl(url)
        if (link == null) { message = "Paste a valid http or https link first."; return }
        busy = true; info = null
        scope.launch {
            try { info = ExtractorRegistry(ctx.applicationContext).extract(link) }
            catch (e: Exception) { message = e.message ?: "Could not find downloadable media." }
            finally { busy = false }
        }
    }
    val shimmer = rememberInfiniteTransition(label = "ambient")
    val drift by shimmer.animateFloat(initialValue = 0.18f, targetValue = 0.6f,
        animationSpec = infiniteRepeatable(tween(6500, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f), tonalElevation = 0.dp) {
            listOf("Home", "Downloads", "Browse", "Settings").forEachIndexed { i, label ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i },
                    icon = { Icon(listOf(Icons.Filled.Home, Icons.Filled.List, Icons.Filled.Search, Icons.Filled.Settings)[i], contentDescription = null) },
                    label = { Text(label, maxLines = 1, fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.19f)))
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.primary.copy(alpha = drift * 0.14f), MaterialTheme.colorScheme.secondary.copy(alpha = (0.6f - drift) * 0.16f), MaterialTheme.colorScheme.background))).padding(padding)) {
            when (tab) {
                0 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("VIORA", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                            Text("YOUR MEDIA UNIVERSE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.5.sp)
                        }
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), onClick = { tab = 3 }) {
                            Text("✦", modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.primary, fontSize = 20.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Find your\nnext moment.", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, lineHeight = 42.sp)
                    Text("Search YouTube or paste a link to save.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(url, { url = it }, placeholder = { Text("Search or paste a link") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, modifier = Modifier.fillMaxWidth(), maxLines = 3, shape = RoundedCornerShape(18.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)))
                            Button(onClick = {
                                if (Format.firstUrl(url) != null) findMedia() else if (url.isNotBlank()) {
                                    browserPage = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", url.trim()).build().toString()
                                    tab = 2
                                } else message = "Type a search or paste a link."
                            }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) { Text(if (busy) "Finding formats…" else if (Format.firstUrl(url) != null) "Find formats  →" else "Explore  →", fontWeight = FontWeight.Bold) }
                        }
                    }
                    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f), onClick = { showBookmarks = !showBookmarks }) {
                        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column { Text("YOUR SHORTCUTS", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium); Text(if (showBookmarks) "Tap to tuck away" else "Open your favorite spaces", style = MaterialTheme.typography.bodyMedium) }
                            Icon(if (showBookmarks) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
                        }
                    }
                    if (showBookmarks) {
                        listOf("YouTube" to "https://www.youtube.com", "TikTok" to "https://www.tiktok.com", "Facebook" to "https://www.facebook.com", "Instagram" to "https://www.instagram.com").forEach { (title, link) ->
                            Surface(onClick = { browserPage = link; tab = 2 }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(title, fontWeight = FontWeight.SemiBold); Text("↗", color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                    Text("Only save media you have permission to download.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    info?.let { media ->
                        HorizontalDivider(); Text(media.title, style = MaterialTheme.typography.titleLarge); Text(media.source)
                        media.formats.forEach { format ->
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val ext = format.ext.replace(Regex("[^a-zA-Z0-9]"), "").take(5).ifBlank { "bin" }
                                    val filename = Format.sanitizeFileName(media.title) + "_" + System.currentTimeMillis() + "." + ext
                                    val e = DownloadEntity(title = media.title, sourceUrl = if (format.engineSelector != null) media.pageUrl else format.url, sourceSite = media.source, originalPageUrl = media.pageUrl, kind = format.kind,
                                        status = DownloadStatus.QUEUED, formatLabel = format.label + if (format.kind == MediaKind.VIDEO && !format.hasAudio) " · no audio" else "", fileName = filename, isHls = format.isHls,
                                        requestHeaders = org.json.JSONObject(format.headers).toString(), engineSelector = format.engineSelector, convertMp3 = format.convertMp3)
                                    try {
                                        val id = withContext(Dispatchers.IO) { app.container.recovery.await(); app.container.database.downloadDao().insert(e) }
                                        try { DownloadService.enqueue(ctx, id) }
                                        catch (ex: Exception) { withContext(Dispatchers.IO) { app.container.database.downloadDao().updateStatus(id, DownloadStatus.FAILED, ex.message) }; throw ex }
                                        tab = 1
                                    } catch (ex: Exception) { message = "Could not start download: ${ex.message ?: "Unknown error"}" }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("↓  ${format.label}   ·   ${format.ext.uppercase()}${if (!format.hasAudio) " · silent" else ""}") }
                        }
                    }
                }
                1 -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Spacer(Modifier.height(18.dp)); Text("YOUR COLLECTION", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp); Text("Downloads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text("Your saved moments, all in one place.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (downloads.isEmpty()) item { Text("Your downloads will appear here.", modifier = Modifier.padding(vertical = 30.dp)) }
                    items(downloads, key = { it.id }) { item ->
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f))) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                                Text("${item.status.name.lowercase().replace('_', ' ')}  ·  ${Format.bytes(item.downloadedBytes)}", style = MaterialTheme.typography.bodySmall)
                                item.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                if (item.status == DownloadStatus.DOWNLOADING) {
                                    if (item.totalBytes > 0) LinearProgressIndicator(progress = { item.progress / 100f }, modifier = Modifier.fillMaxWidth())
                                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    when (item.status) {
                                        DownloadStatus.DOWNLOADING -> TextButton(onClick = { DownloadService.pause(ctx, item.id) }) { Text("Pause") }
                                        DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> TextButton(onClick = { DownloadService.resume(ctx, item.id) }) { Text(if (item.status == DownloadStatus.PAUSED) "Resume" else "Retry") }
                                        DownloadStatus.COMPLETED -> {
                                            TextButton(onClick = {
                                                val raw = item.localUri ?: return@TextButton
                                                val u = if (raw.startsWith("content:")) Uri.parse(raw) else androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", java.io.File(raw))
                                                val mime = when (item.kind) { MediaKind.VIDEO -> "video/*"; MediaKind.AUDIO -> "audio/*"; MediaKind.IMAGE -> "image/*" }
                                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { message = "No app can open this file." }
                                            }) { Text("Open") }
                                            if (item.kind == MediaKind.VIDEO) TextButton(onClick = { DownloadService.extractAudio(ctx, item.id) }) { Text("Extract audio") }
                                        }
                                        else -> Unit
                                    }
                                }
                                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.PAUSED) {
                                    TextButton(onClick = { DownloadService.cancel(ctx, item.id) }) { Text("Cancel download") }
                                }
                                item.originalPageUrl?.let { source ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = { browserPage = source; tab = 2 }) { Text("Open source here") }
                                        TextButton(onClick = {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(source)).addCategory(Intent.CATEGORY_BROWSABLE)
                                            runCatching { ctx.startActivity(Intent.createChooser(intent, "Open source with")) }.onFailure { message = "No app can open this link." }
                                        }) { Text("Open in app ↗") }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize()) {
                    Text("Explore", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(18.dp))
                    Text("Open a page, then copy or share its link to Discover.", modifier = Modifier.padding(horizontal = 18.dp))
                    OutlinedTextField(url, { url = it }, label = { Text("Page URL") }, modifier = Modifier.fillMaxWidth().padding(12.dp), singleLine = true)
                    Button(onClick = { Format.firstUrl(url)?.let { browserPage = it } ?: run { message = "Enter a full web address." } }, modifier = Modifier.padding(horizontal = 12.dp), shape = RoundedCornerShape(16.dp)) { Text("Open page") }
                    key(browserPage) {
                        AndroidView(factory = { WebView(it).apply { webViewClient = WebViewClient(); this.settings.javaScriptEnabled = true; this.settings.domStorageEnabled = true; loadUrl(browserPage) } }, modifier = Modifier.fillMaxSize())
                    }
                }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("MAKE IT YOURS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp)
                    Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Text("Choose your theme")
                    listOf(listOf("Midnight", "Violet", "Daylight"), listOf("Solar", "Aurora", "Ember")).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { choice -> FilterChip(selected = settings.theme == choice, onClick = { scope.launch { app.container.settings.setTheme(choice) } }, label = { Text(choice) }) }
                        }
                    }
                    HorizontalDivider()
                    Text("Floating shortcut", style = MaterialTheme.typography.titleMedium)
                    Text("Optional accessibility shortcut. It opens Viora; it cannot automatically read a video link.")
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open accessibility settings") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Wi-Fi only"); Switch(checked = settings.wifiOnly, onCheckedChange = { scope.launch { app.container.settings.setWifiOnly(it) } }) }
                    HorizontalDivider()
                    Text("Download engine", style = MaterialTheme.typography.titleMedium)
                    Text("Extractor updates help when sites change. Update only while you have a trusted internet connection.")
                    OutlinedButton(enabled = !busy, onClick = { scope.launch {
                        busy = true
                        try {
                            val status = withContext(Dispatchers.IO) {
                                EngineGate.withEngine(ctx) { YoutubeDL.updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE) }
                            }
                            message = "Engine update: ${status?.name?.lowercase()?.replace('_', ' ') ?: "unknown"}."
                        } catch (e: Exception) { message = "Engine update failed: ${e.message ?: "unknown error"}" }
                        finally { busy = false }
                    } }) { Text(if (busy) "Working…" else "Update download engine") }
                    HorizontalDivider()
                    Text("GitHub updates", style = MaterialTheme.typography.titleMedium)
                    Text("Set your public repository as owner/name. Releases need a signed APK and a numeric version tag such as v1.0.1.")
                    OutlinedTextField(repo, { repo = it }, label = { Text("Repository") }, singleLine = true)
                    Button(onClick = { scope.launch { app.container.settings.setGithubRepo(repo); message = "Repository saved." } }) { Text("Save repository") }
                    OutlinedButton(onClick = { scope.launch { busy = true; try { update = UpdateChecker.check(repo); if (update == null) message = "No newer release with an APK found." } catch (e: Exception) { message = e.message ?: "Update check failed" }; busy = false } }, enabled = !busy) { Text("Check for updates") }
                }
            }
        }
    }
    message?.let { msg -> AlertDialog(onDismissRequest = { message = null }, title = { Text("Viora") }, text = { Text(msg) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
    update?.let { release -> AlertDialog(onDismissRequest = { update = null }, title = { Text("Update ${release.version} available") }, text = { Text(release.notes.take(1200).ifBlank { "A newer release is available." }) }, confirmButton = {
        TextButton(enabled = !busy, onClick = { scope.launch { busy = true; try { val f = updateFile ?: UpdateChecker.download(ctx, release).also { updateFile = it }; UpdateChecker.install(ctx, f) } catch (e: Exception) { message = e.message ?: "Update failed" }; busy = false } }) { Text(if (busy) "Downloading…" else if (updateFile != null) "Install update" else "Download & install") }
    }, dismissButton = { TextButton(onClick = { update = null; updateFile = null }) { Text("Later") } }) }
}
