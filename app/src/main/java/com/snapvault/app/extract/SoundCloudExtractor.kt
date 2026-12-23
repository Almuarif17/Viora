package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optArrayOrNull
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject

/**
 * SoundCloud tracks via the public v2 API. NOTE: SoundCloud rotates the
 * public client_id periodically — if this extractor stops working, grab a
 * fresh one from any soundcloud.com page request and update [clientId].
 */
class SoundCloudExtractor : MediaExtractor {

    override val name = "SoundCloud"

    private val clientId = "iZIs9mchVcX5lhVRyQGGAYlNPVldzAoX"

    override fun canHandle(url: String): Boolean = url.contains("soundcloud.com")

    override suspend fun extract(url: String): MediaInfo {
        val resolveUrl = "https://api-v2.soundcloud.com/resolve?url=${java.net.URLEncoder.encode(url, "UTF-8")}&client_id=$clientId"
        val text = Http.fetchText(resolveUrl)
        val root = JSONObject(text)

        val title = root.optStringOrNull("title") ?: "SoundCloud track"
        val artwork = root.optStringOrNull("artwork_url")?.replace("-large", "-t500x500")
        val transcodings = root.optObjectOrNull("media")
            ?.optArrayOrNull("transcodings")
            ?: throw ExtractException("No audio streams found for this track")

        val formats = mutableListOf<MediaFormat>()
        for (i in 0 until transcodings.length()) {
            val t = transcodings.optJSONObject(i) ?: continue
            val preset = t.optStringOrNull("preset") ?: ""
            val transcodingUrl = t.optStringOrNull("url") ?: continue
            // The transcoding URL redirects to the actual file.
            val streamUrl = runCatching {
                val resp = Http.fetchText(transcodingUrl)
                JSONObject(resp).optStringOrNull("url")
            }.getOrNull() ?: transcodingUrl
            val isMp3 = preset.contains("mp3")
            formats += MediaFormat(
                label = if (isMp3) "MP3" else "Audio",
                url = streamUrl,
                kind = MediaKind.AUDIO,
                ext = if (isMp3) "mp3" else "m4a"
            )
        }

        if (formats.isEmpty()) throw ExtractException("No downloadable audio found for this track")
        return MediaInfo(title, artwork, name, url, formats)
    }
}
