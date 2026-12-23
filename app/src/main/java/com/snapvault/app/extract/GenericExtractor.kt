package com.snapvault.app.extract

import com.snapvault.app.core.util.Format
import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http

/**
 * The universal fallback: scrapes any web page for OpenGraph video tags,
 * JSON-LD content URLs, <video>/<audio>/<source> elements, and direct media
 * file links. Also handles links that point straight at a media file.
 */
class GenericExtractor : MediaExtractor {

    override val name = "Web"

    private val mediaExtensions = listOf("mp4", "webm", "mov", "mkv", "m3u8", "mp3", "m4a", "aac", "ogg", "wav", "jpg", "jpeg", "png", "webp", "gif")

    override fun canHandle(url: String): Boolean = url.startsWith("http")

    override suspend fun extract(url: String): MediaInfo {
        // Direct media file link?
        val directExt = Format.extensionFor(url, "")
        if (directExt in mediaExtensions) {
            val kind = when (directExt) {
                "mp3", "m4a", "aac", "ogg", "wav" -> MediaKind.AUDIO
                "jpg", "jpeg", "png", "webp", "gif" -> MediaKind.IMAGE
                else -> MediaKind.VIDEO
            }
            val isHls = directExt == "m3u8"
            return MediaInfo(
                title = url.substringAfterLast('/').substringBefore('?').ifBlank { "Media file" },
                thumbnailUrl = null,
                source = name,
                pageUrl = url,
                formats = listOf(
                    MediaFormat(
                        label = if (isHls) "Stream (HLS)" else directExt.uppercase(),
                        url = url, kind = kind,
                        ext = if (isHls) "ts" else directExt,
                        isHls = isHls
                    )
                )
            )
        }

        val html = Http.fetchText(url)
        val title = meta(html, "og:title") ?: titleTag(html) ?: "Web media"
        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()

        fun add(raw: String, label: String, hintedKind: MediaKind? = null) {
            val clean = resolve(url, unescape(raw.trim()))
            if (clean.isBlank() || !clean.startsWith("http") || !seen.add(clean)) return
            val ext = Format.extensionFor(clean, "")
            val kind = when (ext) {
                "mp3", "m4a", "aac", "ogg", "wav" -> MediaKind.AUDIO
                "jpg", "jpeg", "png", "webp", "gif" -> MediaKind.IMAGE
                else -> hintedKind ?: MediaKind.VIDEO
            }
            val isHls = ext == "m3u8"
            formats += MediaFormat(
                label = if (isHls) "Stream (HLS)" else label,
                url = clean, kind = kind,
                ext = if (isHls) "ts" else ext.ifBlank { "bin" },
                isHls = isHls
            )
        }

        meta(html, "og:video")?.let { add(it, "Video") }
        meta(html, "og:video:url")?.let { add(it, "Video") }
        meta(html, "twitter:player:stream")?.let { add(it, "Video") }
        meta(html, "og:audio")?.let { add(it, "Audio", MediaKind.AUDIO) }

        // JSON-LD contentUrl
        Regex("\"contentUrl\"\\s*:\\s*\"([^\"]+)\"").findAll(html).forEach { add(it.groupValues[1], "Media") }

        // <video src>, <audio src>, <source src>
        Regex("<(?:video|audio|source)[^>]+(?:src|data-src)=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .findAll(html).forEach { add(it.groupValues[1], "Media") }

        // Any direct media URL anywhere in the page (last resort).
        Regex("https?://[^\\s\"'<>]+\\.(?:mp4|webm|m3u8|mp3|m4a)(?:\\?[^\\s\"'<>]*)?").findAll(html)
            .forEach { add(it.value, "Media") }

        if (formats.isEmpty()) {
            throw ExtractException("No downloadable media was found on this page. The post may be private, blocked, or unsupported; try another public link.")
        }
        return MediaInfo(title, meta(html, "og:image"), name, url, formats)
    }

    private fun meta(html: String, property: String): String? {
        val patterns = listOf(
            Regex("<meta[^>]+property=\"$property\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE),
            Regex("<meta[^>]+content=\"([^\"]+)\"[^>]+property=\"$property\"", RegexOption.IGNORE_CASE),
            Regex("<meta[^>]+name=\"$property\"[^>]+content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) p.find(html)?.let { return unescape(it.groupValues[1]) }
        return null
    }

    private fun titleTag(html: String): String? =
        Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.trim()

    private fun unescape(s: String): String =
        s.replace("\\/", "/").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")

    private fun resolve(base: String, candidate: String): String {
        if (candidate.startsWith("http")) return candidate
        return try {
            java.net.URI(base).resolve(candidate).toString()
        } catch (_: Exception) {
            candidate
        }
    }
}
