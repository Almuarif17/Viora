package com.snapvault.app.download

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.snapvault.app.MainActivity
import com.snapvault.app.R
import com.snapvault.app.SnapVaultApp
import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.DownloadEntity
import com.snapvault.app.data.db.DownloadStatus
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.extract.EngineGate
import com.snapvault.app.extract.EngineInfoCache
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the download queue in the foreground so Android does not kill it.
 * The Room database is the single source of truth — the UI observes it, this
 * service writes to it. Pause/resume/cancel arrive as intents (also from the
 * notification buttons).
 */
class DownloadService : Service() {

    private enum class Control { RUNNING, PAUSED, CANCELLED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val controls = ConcurrentHashMap<Long, Control>()
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentId: Long? = null
    private var lastNotificationAt = 0L
    // Accessed only on the main thread, including queue completion.
    private var pendingCount = 0
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { processQueue() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            ACTION_ENQUEUE -> {
                val id = intent.getLongExtra(EXTRA_ID, -1)
                if (id > 0) {
                    startForeground(NOTIFICATION_ID, startingNotification())
                    pendingCount++
                    queue.trySend(id)
                } else stopSelfResult(startId)
            }
            ACTION_PAUSE -> {
                val id = intent.getLongExtra(EXTRA_ID, -1)
                controls[id] = Control.PAUSED
                YoutubeDL.destroyProcessById("snapvault-$id")
            }
            ACTION_RESUME -> {
                val id = intent.getLongExtra(EXTRA_ID, -1)
                if (id > 0) {
                    startForeground(NOTIFICATION_ID, startingNotification())
                    controls[id] = Control.RUNNING
                    pendingCount++
                    queue.trySend(id)
                } else stopSelfResult(startId)
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_ID, -1)
                controls[id] = Control.CANCELLED
                YoutubeDL.destroyProcessById("snapvault-$id")
                scope.launch {
                    val row = dao().getById(id)
                    if (row != null && row.status in setOf(DownloadStatus.PAUSED, DownloadStatus.FAILED)) {
                        File(cacheDir, "downloads/$id.part").delete()
                        dao().updateStatus(id, DownloadStatus.CANCELLED, null)
                    }
                }
            }
            ACTION_EXTRACT_AUDIO -> {
                val id = intent.getLongExtra(EXTRA_ID, -1)
                if (id > 0) scope.launch { extractAudioFor(id) }
            }
        }
        return START_NOT_STICKY
    }

    private fun dao() = (application as SnapVaultApp).container.database.downloadDao()

    private suspend fun processQueue() {
        for (id in queue) {
            try {
                runDownload(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { dao().updateStatus(id, DownloadStatus.FAILED, e.message ?: "Download failed") }
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    pendingCount--
                    if (pendingCount == 0) {
                        releaseWakeLock()
                        if (stopSelfResult(latestStartId)) stopForeground(STOP_FOREGROUND_REMOVE)
                    }
                }
            }
        }
    }

    private fun startingNotification(): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("Viora")
        .setContentText("Preparing download…")
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private suspend fun runDownload(id: Long) {
        (application as SnapVaultApp).container.recovery.await()
        val dao = dao()
        val entity = dao.getById(id) ?: return
        if (entity.status == DownloadStatus.COMPLETED) return
        if (controls[id] == Control.CANCELLED || controls[id] == Control.PAUSED) {
            dao.updateStatus(id, if (controls[id] == Control.CANCELLED) DownloadStatus.CANCELLED else DownloadStatus.PAUSED, null)
            controls.remove(id)
            return
        }

        currentId = id
        startForeground(NOTIFICATION_ID, buildNotification(entity, 0, -1, 0.0, downloading = true))
        // Wi-Fi-only mode: wait until a Wi-Fi network is available.
        val settings = (application as SnapVaultApp).container.settings.settings.first()
        if (settings.wifiOnly) {
            while (!isOnWifi()) {
                dao.updateStatus(id, DownloadStatus.QUEUED, null)
                delay(5_000)
                if (controls[id] == Control.CANCELLED) {
                    dao.updateStatus(id, DownloadStatus.CANCELLED, null)
                    return
                }
            }
        }

        controls.putIfAbsent(id, Control.RUNNING)
        acquireWakeLock()

        val partFile = File(cacheDir, "downloads/$id.part")
        val startFrom = if (partFile.exists()) partFile.length() else 0L
        dao.updateStatus(id, DownloadStatus.DOWNLOADING, null)

        var lastBytes = startFrom
        var lastAt = System.currentTimeMillis()
        var lastDbWrite = 0L

        try {
            val engine = DownloadEngine(Http.client)
            val headersJson = org.json.JSONObject(entity.requestHeaders)
            val headers = headersJson.keys().asSequence().associateWith { headersJson.getString(it) }
            val threads = settings.downloadThreads
            val isPaused: () -> Boolean = { controls[id] != Control.RUNNING }
            val onProgress: (Long, Long) -> Unit = { downloaded, total ->
                val now = System.currentTimeMillis()
                val speed = if (now > lastAt && downloaded > lastBytes) {
                    (downloaded - lastBytes) * 1000.0 / (now - lastAt)
                } else 0.0
                if (speed > 0) {
                    lastBytes = downloaded
                    lastAt = now
                }
                if (now - lastDbWrite > 400) {
                    lastDbWrite = now
                    kotlinx.coroutines.runBlocking {
                        dao.updateProgress(id, DownloadStatus.DOWNLOADING, downloaded, total, speed, null)
                    }
                }
                if (now - lastNotificationAt > 300) {
                    lastNotificationAt = now
                    val progress = if (total > 0) Format.percent(downloaded, total) else 0
                    notify(buildNotification(entity, progress, total, speed, downloading = true))
                }
            }

            val written = if (entity.engineSelector != null) {
                downloadWithYtDlp(id, entity, partFile, isPaused, onProgress)
            } else if (entity.isHls) {
                engine.downloadHls(entity.sourceUrl, partFile, headers, onProgress, isPaused)
            } else {
                engine.downloadDirect(entity.sourceUrl, partFile, headers, threads, startFrom, onProgress, isPaused)
            }

            if (controls[id] == Control.CANCELLED) {
                partFile.delete()
                dao.updateStatus(id, DownloadStatus.CANCELLED, null)
                return
            }

            // Never publish a mislabeled or incomplete media type as a successful download.
            // Explicitly selected video-only formats remain valid and are labeled as such.
            val explicitlySilent = entity.formatLabel.contains("no audio", ignoreCase = true)
            try {
                MediaValidation.validate(partFile, entity.kind,
                    requireAudio = entity.kind == MediaKind.VIDEO && !explicitlySilent,
                    expectMp3 = entity.kind == MediaKind.AUDIO && entity.fileName.endsWith(".mp3", true))
            } catch (e: DownloadException) {
                partFile.delete()
                throw e
            }
            if (controls[id] == Control.CANCELLED || controls[id] == Control.PAUSED) throw PausedException()
            // Publish into the gallery (MediaStore on Android 10+, legacy path below).
            val published = publish(partFile, entity)
            partFile.delete()
            dao.markCompleted(id, published, written, written, System.currentTimeMillis())
            notify(buildNotification(entity.copy(status = DownloadStatus.COMPLETED), 100, written, 0.0, downloading = false))
        } catch (e: PausedException) {
            if (controls[id] == Control.CANCELLED) {
                partFile.delete()
                dao.updateStatus(id, DownloadStatus.CANCELLED, null)
            } else {
                val downloaded = if (partFile.exists()) partFile.length() else 0L
                dao.updateProgress(id, DownloadStatus.PAUSED, downloaded, entity.totalBytes, 0.0, null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val stopped = controls[id]
            if (stopped == Control.CANCELLED || stopped == Control.PAUSED) {
                partFile.delete()
                dao.updateStatus(id, if (stopped == Control.CANCELLED) DownloadStatus.CANCELLED else DownloadStatus.PAUSED, null)
            } else {
                dao.updateStatus(id, DownloadStatus.FAILED, e.message ?: "Download failed")
                notify(buildNotification(entity, 0, -1, 0.0, downloading = false, error = e.message))
            }
        } finally {
            controls.remove(id)
            currentId = null
        }
    }

    /** Run yt-dlp against the original page; it handles separate streams and FFmpeg. */
    private suspend fun downloadWithYtDlp(id: Long, entity: DownloadEntity, dest: File, isPaused: () -> Boolean, onProgress: (Long, Long) -> Unit): Long {
        val jobDir = File(cacheDir, "engine/$id")
        jobDir.deleteRecursively()
        check(jobDir.mkdirs() || jobDir.isDirectory) { "Could not prepare download directory" }
        try {
            return EngineGate.withEngine(applicationContext) {
                FFmpeg.init(applicationContext)
                if (isPaused()) throw PausedException()
                fun execute(cached: File?): com.yausername.youtubedl_android.YoutubeDLResponse {
                    val request = if (cached != null) YoutubeDLRequest(emptyList())
                        .addOption("--load-info-json", cached.absolutePath)
                    else YoutubeDLRequest(entity.sourceUrl)
                    request.addOption("--ignore-config").addOption("--no-playlist")
                        .addOption("--socket-timeout", "20")
                        .addOption("-f", entity.engineSelector!!)
                        .addOption("-o", File(jobDir, "media.%(ext)s").absolutePath)
                        .addOption("--print", "after_move:filepath")
                        // --print silences yt-dlp, so without these the progress callback never fires.
                        .addOption("--progress").addOption("--newline")
                    if (entity.convertMp3) request.addOption("--extract-audio").addOption("--audio-format", "mp3")
                    else request.addOption("--merge-output-format", "mp4")
                    var lastReport = 0L
                    return YoutubeDL.execute(request, "snapvault-$id") { _, _, _ ->
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 700) {
                            lastReport = now
                            val bytes = jobDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                            onProgress(bytes, -1L) // total is not reliable across merge/conversion stages
                        }
                    }
                }
                val cached = EngineInfoCache.get(applicationContext, entity.sourceUrl)
                val response = try {
                    execute(cached)
                } catch (e: Exception) {
                    if (cached == null || isPaused()) throw e
                    // A signed URL may expire or fail. Discard partial output and
                    // refresh the source once rather than silently failing.
                    EngineInfoCache.remove(applicationContext, entity.sourceUrl)
                    jobDir.deleteRecursively()
                    check(jobDir.mkdirs() || jobDir.isDirectory)
                    execute(null)
                }
                if (isPaused()) throw PausedException()
                val parent = jobDir.canonicalFile
                val output = response.out.lineSequence().map { File(it.trim()) }
                    .firstOrNull { it.isFile && it.canonicalFile.parentFile == parent }
                    ?: throw DownloadException("Download finished but the output file was not found")
                if (output.length() <= 0) throw DownloadException("The downloaded file is empty")
                val expectedExt = if (entity.convertMp3) "mp3" else "mp4"
                if (!output.extension.equals(expectedExt, ignoreCase = true))
                    throw DownloadException("Unexpected output type ${output.extension}")
                dest.parentFile?.mkdirs()
                output.copyTo(dest, overwrite = true)
                dest.length()
            }
        } finally {
            jobDir.deleteRecursively()
        }
    }

    private suspend fun extractAudioFor(id: Long) {
        val dao = dao()
        val entity = dao.getById(id) ?: return
        if (entity.kind != MediaKind.VIDEO || entity.status != DownloadStatus.COMPLETED) return
        val uriString = entity.localUri ?: return
        dao.updateStatus(id, DownloadStatus.EXTRACTING_AUDIO, null)
        try {
            val tempOut = File(cacheDir, "audio_${id}_${System.currentTimeMillis()}.m4a")
            val sourceFile = File(uriString)
            val audioFile = if (sourceFile.exists()) {
                AudioExtractor.extractAudio(sourceFile, tempOut)
            } else {
                AudioExtractor.extractAudioFromUri(Uri.parse(uriString), tempOut) {
                    contentResolver.openInputStream(Uri.parse(uriString))
                        ?: throw DownloadException("Cannot open video file")
                }
            }
            val audioEntity = entity.copy(
                id = 0,
                title = "${entity.title} (audio)",
                kind = MediaKind.AUDIO,
                status = DownloadStatus.COMPLETED,
                formatLabel = "Audio · M4A",
                fileName = Format.sanitizeFileName("${entity.title} (audio)") + ".m4a",
                partPath = null,
                localUri = null,
                totalBytes = audioFile.length(),
                downloadedBytes = audioFile.length(),
                createdAt = System.currentTimeMillis(),
                finishedAt = System.currentTimeMillis()
            )
            val published = publish(audioFile, audioEntity)
            audioFile.delete()
            val newId = dao.insert(audioEntity.copy(localUri = published))
            dao.updateStatus(id, DownloadStatus.COMPLETED, null)
            notify(buildNotification(audioEntity.copy(id = newId, localUri = published), 100, audioFile.length(), 0.0, downloading = false))
        } catch (e: Exception) {
            dao.updateStatus(id, DownloadStatus.COMPLETED, e.message)
            notify(buildNotification(entity, 0, -1, 0.0, downloading = false, error = "Audio extraction failed: ${e.message}"))
        }
    }

    /** Copies a finished file into the system gallery. Returns a content URI (API 29+) or a path. */
    private fun publish(file: File, entity: DownloadEntity): String {
        val mime = mimeFor(entity.fileName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (entity.kind) {
                MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                MediaKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                MediaKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val relativePath = when (entity.kind) {
                MediaKind.VIDEO -> "Movies/SnapVault"
                MediaKind.AUDIO -> "Music/SnapVault"
                MediaKind.IMAGE -> "Pictures/SnapVault"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, entity.fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(collection, values)
                ?: throw DownloadException("Could not save to gallery")
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                } ?: throw DownloadException("Could not write file")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                if (contentResolver.update(uri, values, null, null) != 1) throw DownloadException("Could not finalize saved media")
                uri.toString()
            } catch (e: Exception) {
                runCatching { contentResolver.delete(uri, null, null) }
                throw e
            }
        } else {
            // Android 8–9: public external storage (WRITE_EXTERNAL_STORAGE is requested at runtime).
            val dirName = when (entity.kind) {
                MediaKind.VIDEO -> android.os.Environment.DIRECTORY_MOVIES
                MediaKind.AUDIO -> android.os.Environment.DIRECTORY_MUSIC
                MediaKind.IMAGE -> android.os.Environment.DIRECTORY_PICTURES
            }
            val dir = File(android.os.Environment.getExternalStoragePublicDirectory(dirName), "SnapVault")
            dir.mkdirs()
            val dest = File(dir, entity.fileName)
            file.copyTo(dest, overwrite = true)
            dest.absolutePath
        }
    }

    private fun mimeFor(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "ts" -> "video/mp2ts"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "application/octet-stream"
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SnapVault:Download").apply {
            acquire(6 * 60 * 60 * 1000L) // 6h safety cap
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun notify(notification: Notification) {
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(
        entity: DownloadEntity,
        progress: Int,
        total: Long,
        speed: Double,
        downloading: Boolean,
        error: String? = null
    ): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = when {
            error != null -> error
            downloading && total > 0 -> "${Format.bytes(entity.downloadedBytes)} / ${Format.bytes(total)} · ${Format.speed(speed)}"
            downloading -> "Downloading… ${Format.speed(speed)}"
            entity.status == DownloadStatus.COMPLETED -> "Saved to your library"
            else -> entity.status.name.lowercase().replaceFirstChar { it.uppercase() }
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(entity.title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(downloading)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (downloading) {
            builder.setProgress(if (total > 0) 100 else 0, progress, total <= 0)
            builder.addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.action_pause),
                actionIntent(ACTION_PAUSE, entity.id)
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_cancel),
                actionIntent(ACTION_CANCEL, entity.id)
            )
        }
        return builder.build()
    }

    private fun actionIntent(action: String, id: Long): PendingIntent =
        PendingIntent.getService(
            this, id.toInt(), Intent(this, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_ENQUEUE = "com.snapvault.app.ENQUEUE"
        const val ACTION_PAUSE = "com.snapvault.app.PAUSE"
        const val ACTION_RESUME = "com.snapvault.app.RESUME"
        const val ACTION_CANCEL = "com.snapvault.app.CANCEL"
        const val ACTION_EXTRACT_AUDIO = "com.snapvault.app.EXTRACT_AUDIO"
        const val EXTRA_ID = "id"

        fun enqueue(context: Context, id: Long) {
            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java).setAction(ACTION_ENQUEUE).putExtra(EXTRA_ID, id))
        }

        fun pause(context: Context, id: Long) {
            context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_PAUSE).putExtra(EXTRA_ID, id))
        }

        fun resume(context: Context, id: Long) {
            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java).setAction(ACTION_RESUME).putExtra(EXTRA_ID, id))
        }

        fun cancel(context: Context, id: Long) {
            context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, id))
        }

        fun extractAudio(context: Context, id: Long) {
            context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_EXTRACT_AUDIO).putExtra(EXTRA_ID, id))
        }
    }
}
