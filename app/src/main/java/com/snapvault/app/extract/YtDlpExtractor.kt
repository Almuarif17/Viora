package com.snapvault.app.extract

import android.content.Context
import com.snapvault.app.data.db.MediaKind
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import java.net.URI
import java.util.Locale

/** Experimental metadata adapter. Only single direct HTTP media files are exposed.
 * Adaptive manifests, separate-stream merging and transcoding are not implemented here. */
class YtDlpExtractor(private val context: Context) : MediaExtractor {
    override val name = "yt-dlp"
    override fun canHandle(url: String) = true

    override suspend fun extract(url: String): MediaInfo {
        val request = YoutubeDLRequest(url)
            .addOption("--no-playlist")
            .addOption("--ignore-config")
            .addOption("--socket-timeout", "20")
        val result = EngineGate.withEngine(context) {
            val cachedInfo = EngineInfoCache.get(context, url)?.let { cached ->
                runCatching { YoutubeDL.objectMapper.readValue(cached.readText(), VideoInfo::class.java) }.getOrNull()
                    ?.takeUnless { it.formats.isNullOrEmpty() }
            }
            if (cachedInfo != null) cachedInfo else {
                request.addOption("--dump-json")
                val response = YoutubeDL.execute(request)
                val info = YoutubeDL.objectMapper.readValue(response.out, VideoInfo::class.java)
                // Cache stays app-private, short lived, and falls back to a fresh extraction.
                runCatching { EngineInfoCache.put(context, url, response.out) }
                info
            }
        }
        val formats = result.formats.orEmpty().mapNotNull { f ->
            val direct = f.url ?: return@mapNotNull null
            val uri = runCatching { URI(direct) }.getOrNull() ?: return@mapNotNull null
            if (uri.scheme !in listOf("http", "https") || uri.host.isNullOrBlank()) return@mapNotNull null
            if (f.manifestUrl != null || uri.path.orEmpty().endsWith(".m3u8", ignoreCase = true)) return@mapNotNull null
            val ext = f.ext?.lowercase(Locale.ROOT) ?: return@mapNotNull null
            if (ext !in setOf("mp4", "m4a", "webm", "mp3", "aac", "ogg", "wav")) return@mapNotNull null
            val kind = if (f.vcodec == "none" || ext in setOf("m4a", "mp3", "aac", "ogg", "wav")) MediaKind.AUDIO else MediaKind.VIDEO
            val label = buildString {
                append(if (kind == MediaKind.AUDIO) "Audio" else "Video")
                if (f.height > 0) append(" · ${f.height}p") else if (!f.formatNote.isNullOrBlank()) append(" · ${f.formatNote}")
                if (kind == MediaKind.VIDEO && f.acodec.isNullOrBlank()) append(" · sound unverified")
            }
            MediaFormat(label, direct, kind, ext, sizeBytes = f.fileSize.takeIf { it > 0 },
                headers = f.httpHeaders ?: result.httpHeaders.orEmpty(), hasAudio = !f.acodec.equals("none", ignoreCase = true))
        }.distinctBy { it.url }
        if (result.formats.isNullOrEmpty() && formats.isEmpty()) throw ExtractException("The extractor found no downloadable formats.")
        val choices = formats.toMutableList()
        if (result.formats.orEmpty().any { !it.vcodec.isNullOrBlank() && it.vcodec != "none" }) {
            choices.add(0, MediaFormat("Best available video + audio · MP4", url, MediaKind.VIDEO, "mp4",
                engineSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]"))
        }
        if (result.formats.orEmpty().any { !it.acodec.isNullOrBlank() && it.acodec != "none" }) {
            choices.add(MediaFormat("MP3 · convert audio", url, MediaKind.AUDIO, "mp3",
                engineSelector = "bestaudio/best", convertMp3 = true))
        }
        return MediaInfo(result.title ?: "Media", result.thumbnail, result.extractor ?: name, url, choices)
    }
}
