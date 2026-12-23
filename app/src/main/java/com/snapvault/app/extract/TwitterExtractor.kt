package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optArrayOrNull
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject

/**
 * X (Twitter) posts via the public syndication endpoint, which returns every
 * video variant (mp4 renditions + the HLS playlist).
 */
class TwitterExtractor : MediaExtractor {

    override val name = "X (Twitter)"

    private val idRegex = Regex("(?:twitter\\.com|x\\.com)/[^/]+/status/(\\d+)")

    override fun canHandle(url: String): Boolean =
        url.contains("twitter.com") || url.contains("x.com")

    override suspend fun extract(url: String): MediaInfo {
        val id = idRegex.find(url)?.groupValues?.get(1)
            ?: throw ExtractException("Not an X/Twitter post link")
        val apiUrl = "https://cdn.syndication.twimg.com/tweet-result?id=$id&token=a"
        val text = Http.fetchText(apiUrl, mapOf("Referer" to "https://twitter.com/"))
        val root = JSONObject(text)

        val media = root.optObjectOrNull("media")
        val videoInfo = media?.optObjectOrNull("video_info")
            ?: throw ExtractException("No video in this post (it may be a photo-only post or protected)")

        val title = root.optStringOrNull("text")?.take(120) ?: "X post"
        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()

        videoInfo.optArrayOrNull("variants")?.let { arr ->
            for (i in 0 until arr.length()) {
                val v = arr.optJSONObject(i) ?: continue
                val variantUrl = v.optStringOrNull("url") ?: continue
                if (!seen.add(variantUrl)) continue
                val contentType = v.optStringOrNull("content_type") ?: ""
                val bitrate = v.optInt("bitrate", 0)
                when {
                    contentType.contains("mpegurl") || variantUrl.contains(".m3u8") ->
                        formats += MediaFormat(
                            label = "Best quality (stream)",
                            url = variantUrl, kind = MediaKind.VIDEO, ext = "ts", isHls = true
                        )
                    else -> {
                        val kbps = if (bitrate > 0) " · ${(bitrate / 1000)} kbps" else ""
                        formats += MediaFormat(
                            label = "Video$kbps",
                            url = variantUrl, kind = MediaKind.VIDEO, ext = "mp4"
                        )
                    }
                }
            }
        }

        // Photo posts: fall back to the media image.
        if (formats.isEmpty()) {
            media?.optArrayOrNull("media_url_https")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotEmpty() }?.let { img ->
                        formats += MediaFormat("Photo", img, MediaKind.IMAGE, "jpg")
                    }
                }
            }
        }

        if (formats.isEmpty()) throw ExtractException("No downloadable media found in this post")
        return MediaInfo(title, null, name, url, formats)
    }
}
