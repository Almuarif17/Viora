package com.snapvault.app.extract

import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http

/**
 * Facebook public videos. Facebook embeds the direct stream URLs in the page
 * JSON ("video_url" / "playable_url" / "hd_src"). Best-effort: private posts
 * and login-walled content cannot be extracted.
 */
class FacebookExtractor : MediaExtractor {

    override val name = "Facebook"

    override fun canHandle(url: String): Boolean =
        url.contains("facebook.com") || url.contains("fb.watch") || url.contains("fb.com")

    override suspend fun extract(url: String): MediaInfo {
        val html = try {
            Http.fetchText(url, mapOf("Referer" to "https://www.facebook.com/"))
        } catch (e: Http.HttpException) {
            if (e.code == 400 || e.code == 403) {
                // Some public share links reject mobile browser requests but resolve for
                // Facebook's link-preview client. This does not grant login access.
                try {
                    Http.fetchText(url, mapOf("User-Agent" to "facebookexternalhit/1.1", "Referer" to "https://www.facebook.com/"))
                } catch (_: Exception) {
                    throw ExtractException("Facebook rejected this link (HTTP ${e.code}). Try a public video's direct link; this prototype cannot resolve every reel.")
                }
            } else throw e
        }
        val title = meta(html, "og:title") ?: "Facebook video"

        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()

        fun add(rawUrl: String, label: String) {
            val clean = unescape(rawUrl)
            if (clean.isBlank() || !clean.startsWith("http")) return
            if (!seen.add(clean)) return
            formats += MediaFormat(
                label = label,
                url = clean,
                kind = MediaKind.VIDEO,
                ext = Format.extensionFor(clean, "mp4"),
                headers = mapOf("Referer" to "https://www.facebook.com/")
            )
        }

        Regex("\"hd_src\"\\s*:\\s*\"([^\"]+)\"").findAll(html).forEach { add(it.groupValues[1], "HD") }
        Regex("\"video_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html).forEach { add(it.groupValues[1], "Video") }
        Regex("\"playable_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html).forEach { add(it.groupValues[1], "Video") }
        Regex("\"playable_url_quality_hd\"\\s*:\\s*\"([^\"]+)\"").findAll(html).forEach { add(it.groupValues[1], "HD") }
        meta(html, "og:video")?.let { add(it, "Video") }
        meta(html, "og:video:url")?.let { add(it, "Video") }

        if (formats.isEmpty()) {
            throw ExtractException("Facebook opened the page but did not provide a downloadable video. This reel may need login or use an unsupported format; try another public link.")
        }
        return MediaInfo(title, meta(html, "og:image"), name, url, formats)
    }

    private fun meta(html: String, property: String): String? {
        val patterns = listOf(
            Regex("<meta[^>]+property=\"$property\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE),
            Regex("<meta[^>]+content=\"([^\"]+)\"[^>]+property=\"$property\"", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) p.find(html)?.let { return unescape(it.groupValues[1]) }
        return null
    }

    private fun unescape(s: String): String =
        s.replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003D", "=")
            .replace("\\u002F", "/")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
}
