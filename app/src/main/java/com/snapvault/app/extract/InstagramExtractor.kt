package com.snapvault.app.extract

import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http

/**
 * Instagram posts/reels via the public embed page, which carries the direct
 * "video_url" and "display_url" in its JSON. Private accounts cannot be read.
 */
class InstagramExtractor : MediaExtractor {

    override val name = "Instagram"

    private val codeRegex = Regex("instagram\\.com/(?:p|reel|tv)/([A-Za-z0-9_-]+)")

    override fun canHandle(url: String): Boolean = url.contains("instagram.com")

    override suspend fun extract(url: String): MediaInfo {
        val code = codeRegex.find(url)?.groupValues?.get(1)
            ?: throw ExtractException("Not an Instagram post link")
        val embedUrl = "https://www.instagram.com/p/$code/embed/"
        val html = Http.fetchText(embedUrl, mapOf("Referer" to "https://www.instagram.com/"))

        val title = meta(html, "og:title") ?: "Instagram post"
        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()

        fun add(raw: String, label: String, kind: MediaKind, ext: String) {
            val clean = unescape(raw)
            if (clean.isBlank() || !clean.startsWith("http") || !seen.add(clean)) return
            formats += MediaFormat(
                label = label, url = clean, kind = kind, ext = ext,
                headers = mapOf("Referer" to "https://www.instagram.com/")
            )
        }

        Regex("\"video_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html)
            .forEach { add(it.groupValues[1], "Video", MediaKind.VIDEO, "mp4") }
        Regex("\"display_url\"\\s*:\\s*\"([^\"]+)\"").findAll(html)
            .forEach { add(it.groupValues[1], "Photo", MediaKind.IMAGE, "jpg") }
        meta(html, "og:video")?.let { add(it, "Video", MediaKind.VIDEO, "mp4") }
        meta(html, "og:image")?.let { add(it, "Photo", MediaKind.IMAGE, "jpg") }

        if (formats.isEmpty()) {
            throw ExtractException("No public media found. Private Instagram accounts cannot be downloaded.")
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
        s.replace("\\/", "/").replace("&amp;", "&").replace("&quot;", "\"")
}
