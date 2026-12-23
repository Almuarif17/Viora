package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject

/**
 * Vimeo public videos: oEmbed for metadata + the page's embedded config JSON
 * for the progressive mp4 renditions.
 */
class VimeoExtractor : MediaExtractor {

    override val name = "Vimeo"

    override fun canHandle(url: String): Boolean = url.contains("vimeo.com")

    override suspend fun extract(url: String): MediaInfo {
        val oembedText = runCatching {
            Http.fetchText("https://vimeo.com/api/oembed.json?url=${java.net.URLEncoder.encode(url, "UTF-8")}")
        }.getOrNull()
        val oembed = oembedText?.let { runCatching { JSONObject(it) }.getOrNull() }
        val title = oembed?.optStringOrNull("title") ?: "Vimeo video"
        val thumbnail = oembed?.optStringOrNull("thumbnail_url")

        val html = Http.fetchText(url)
        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()

        // Progressive renditions live in the player config JSON.
        Regex("\"url\"\\s*:\\s*\"(https:[^\"]+\\.mp4[^\"]*)\"").findAll(html).forEach { match ->
            val clean = match.groupValues[1].replace("\\/", "/")
            if (seen.add(clean)) {
                val quality = Regex("_(\\d{3,4})p").find(clean)?.groupValues?.get(1)
                formats += MediaFormat(
                    label = if (quality != null) "${quality}p" else "Video",
                    url = clean, kind = MediaKind.VIDEO, ext = "mp4"
                )
            }
        }

        if (formats.isEmpty()) throw ExtractException("No downloadable video found on this Vimeo page")
        return MediaInfo(title, thumbnail, name, url, formats)
    }
}
