package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind

/** One downloadable rendition (a quality option) found by an extractor. */
data class MediaFormat(
    val label: String,                 // "720p", "HD 1080p", "Audio · 128 kbps"
    val url: String,
    val kind: MediaKind,
    val ext: String,                   // "mp4", "m3u8", "mp3", "jpg"
    val sizeBytes: Long? = null,
    val headers: Map<String, String> = emptyMap(),
    val isHls: Boolean = false,
    val hasAudio: Boolean = true,      // false for video-only adaptive streams
    val engineSelector: String? = null, // internal yt-dlp selection, never a direct URL
    val convertMp3: Boolean = false
)

/** Everything an extractor learned about a page/link. */
data class MediaInfo(
    val title: String,
    val thumbnailUrl: String?,
    val source: String,                // "YouTube", "Facebook", ...
    val pageUrl: String,
    val formats: List<MediaFormat>
) {
    val videos: List<MediaFormat> get() = formats.filter { it.kind == MediaKind.VIDEO }
    val audios: List<MediaFormat> get() = formats.filter { it.kind == MediaKind.AUDIO }
    val images: List<MediaFormat> get() = formats.filter { it.kind == MediaKind.IMAGE }
}

interface MediaExtractor {
    val name: String
    fun canHandle(url: String): Boolean
    suspend fun extract(url: String): MediaInfo
}

class ExtractException(message: String) : Exception(message)
