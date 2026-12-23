package com.snapvault.app.extract

import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optArrayOrNull
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject

/**
 * YouTube via the InnerTube player API (the same endpoint the official app
 * uses). The ANDROID client returns direct, non-ciphered stream URLs, which
 * keeps this extractor dependency-free. If YouTube ever rotates the API key
 * or client version, update [API_KEY] / [CLIENT_VERSION] below.
 */
class YouTubeExtractor : MediaExtractor {

    override val name = "YouTube"

    private val apiKey = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8y0"
    private val clientVersion = "19.47.53"

    override fun canHandle(url: String): Boolean = videoId(url) != null

    override suspend fun extract(url: String): MediaInfo {
        val id = videoId(url) ?: throw ExtractException("Not a YouTube link")
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "ANDROID")
                .put("clientVersion", clientVersion)
                .put("androidSdkVersion", 30)
                .put("hl", "en")
                .put("gl", "US")))
            .put("videoId", id)
            .put("contentCheckOk", true)
            .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject()
                .put("vis", 0)
                .put("splay", false)
                .put("lactMilliseconds", "-1")))

        val responseText = Http.client.newCall(
            Http.postJson("https://www.youtube.com/youtubei/v1/player?key=$apiKey", body.toString())
        ).execute().use { response ->
            if (!response.isSuccessful) throw ExtractException("YouTube request failed (HTTP ${response.code})")
            response.body?.string() ?: throw ExtractException("Empty response from YouTube")
        }

        val root = JSONObject(responseText)
        val status = root.optObjectOrNull("playabilityStatus")?.optStringOrNull("status")
        if (status != "OK") {
            val reason = root.optObjectOrNull("playabilityStatus")?.optStringOrNull("reason")
                ?: "This video cannot be downloaded (age-restricted, private, or region-locked)"
            throw ExtractException(reason)
        }

        val details = root.optObjectOrNull("videoDetails")
        val title = details?.optStringOrNull("title") ?: "YouTube video"
        val thumbnail = details?.optObjectOrNull("thumbnail")
            ?.optArrayOrNull("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optStringOrNull("url") else null }

        val streaming = root.optObjectOrNull("streamingData")
            ?: throw ExtractException("No downloadable streams found")

        val formats = mutableListOf<MediaFormat>()

        // Muxed formats (video + audio in one file) — the most compatible.
        streaming.optArrayOrNull("formats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val url = f.optStringOrNull("url") ?: continue
                val mime = f.optStringOrNull("mimeType") ?: ""
                val quality = f.optStringOrNull("qualityLabel") ?: "Video"
                val size = f.optString("approxContentLength", "").toLongOrNull()
                formats += MediaFormat(
                    label = quality,
                    url = url,
                    kind = MediaKind.VIDEO,
                    ext = if (mime.contains("webm")) "webm" else "mp4",
                    sizeBytes = size
                )
            }
        }

        // Adaptive formats: video-only and audio-only.
        streaming.optArrayOrNull("adaptiveFormats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val url = f.optStringOrNull("url") ?: continue
                val mime = f.optStringOrNull("mimeType") ?: ""
                val size = f.optString("approxContentLength", "").toLongOrNull()
                when {
                    mime.startsWith("audio") -> {
                        val bitrate = f.optInt("bitrate", 0)
                        val kbps = if (bitrate > 0) (bitrate / 1000) else 0
                        formats += MediaFormat(
                            label = if (kbps > 0) "Audio · $kbps kbps" else "Audio",
                            url = url,
                            kind = MediaKind.AUDIO,
                            ext = if (mime.contains("webm")) "webm" else "m4a",
                            sizeBytes = size
                        )
                    }
                    mime.startsWith("video") -> {
                        val quality = f.optStringOrNull("qualityLabel") ?: "Video"
                        formats += MediaFormat(
                            label = "$quality · no audio",
                            url = url,
                            kind = MediaKind.VIDEO,
                            ext = if (mime.contains("webm")) "webm" else "mp4",
                            sizeBytes = size,
                            hasAudio = false
                        )
                    }
                }
            }
        }

        // HLS manifest (best quality, needs the HLS downloader).
        streaming.optStringOrNull("hlsManifestUrl")?.let { hls ->
            formats += MediaFormat(
                label = "Best quality (stream)",
                url = hls,
                kind = MediaKind.VIDEO,
                ext = "ts",
                isHls = true
            )
        }

        if (formats.isEmpty()) throw ExtractException("No downloadable streams found for this video")

        // Muxed first (sorted by resolution), then adaptive, audio last.
        val sorted = formats.sortedWith(
            compareBy<MediaFormat> { it.kind.ordinal }
                .thenByDescending { it.hasAudio }
                .thenByDescending { heightOf(it.label) }
        )
        return MediaInfo(title, thumbnail, name, url, sorted)
    }

    private fun heightOf(label: String): Int =
        Regex("(\\d{3,4})p").find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    companion object {
        private val ID_REGEX = Regex("[A-Za-z0-9_-]{11}")

        fun videoId(url: String): String? {
            val patterns = listOf(
                Regex("[?&]v=([A-Za-z0-9_-]{11})"),
                Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
                Regex("youtube\\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})"),
                Regex("youtube\\.com/clip/([A-Za-z0-9_-]{11})")
            )
            for (pattern in patterns) {
                pattern.find(url)?.let { return it.groupValues[1] }
            }
            return null
        }
    }
}
