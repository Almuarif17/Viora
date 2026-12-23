package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optArrayOrNull
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject
import org.json.JSONArray

/**
 * Reddit posts via the public JSON endpoint: native video (fallback_url),
 * gallery images, and direct image links.
 */
class RedditExtractor : MediaExtractor {

    override val name = "Reddit"

    override fun canHandle(url: String): Boolean = url.contains("reddit.com")

    override suspend fun extract(url: String): MediaInfo {
        val jsonUrl = if (url.endsWith(".json")) url else url.trimEnd('/') + ".json"
        val text = Http.fetchText(jsonUrl, mapOf("User-Agent" to Http.DESKTOP_UA))
        val root = JSONArray(text)
        val post = root.optJSONObject(0)?.optObjectOrNull("data")
            ?.optArrayOrNull("children")?.optJSONObject(0)?.optObjectOrNull("data")
            ?: throw ExtractException("Could not read this Reddit post")

        val title = post.optStringOrNull("title") ?: "Reddit post"
        val thumbnail = post.optStringOrNull("thumbnail")?.takeIf { it.startsWith("http") }
        val formats = mutableListOf<MediaFormat>()

        post.optObjectOrNull("media")?.optObjectOrNull("reddit_video")
            ?.optStringOrNull("fallback_url")?.let { videoUrl ->
                formats += MediaFormat("Video · no audio", videoUrl, MediaKind.VIDEO, "mp4", hasAudio = false)
            }

        post.optObjectOrNull("gallery_data")?.optArrayOrNull("items")?.let { items ->
            val mediaMap = post.optObjectOrNull("media_metadata")
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val mediaId = item.optStringOrNull("media_id") ?: continue
                val meta = mediaMap?.optObjectOrNull(mediaId) ?: continue
                val source = meta.optObjectOrNull("s")?.optStringOrNull("u") ?: continue
                formats += MediaFormat(
                    "Photo ${i + 1}",
                    source.replace("&amp;", "&"),
                    MediaKind.IMAGE, "jpg"
                )
            }
        }

        post.optStringOrNull("url")?.takeIf { it.matches(Regex(".*\\.(jpg|jpeg|png|webp)(\\?.*)?$", RegexOption.IGNORE_CASE)) }
            ?.let { img -> formats += MediaFormat("Photo", img, MediaKind.IMAGE, "jpg") }

        if (formats.isEmpty()) throw ExtractException("No downloadable media found in this Reddit post")
        return MediaInfo(title, thumbnail, name, url, formats)
    }
}
