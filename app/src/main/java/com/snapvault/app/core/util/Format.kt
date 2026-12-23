package com.snapvault.app.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {

    fun bytes(bytes: Long): String {
        if (bytes < 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    fun speed(bytesPerSecond: Double): String =
        if (bytesPerSecond <= 0) "0 B/s" else bytes(bytesPerSecond.toLong()) + "/s"

    fun percent(downloaded: Long, total: Long): Int =
        if (total <= 0) 0 else ((downloaded.toDouble() / total) * 100).toInt().coerceIn(0, 100)

    fun dateTime(epochMs: Long): String =
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMs))

    /** Removes characters that are illegal in file names on Android / Windows. */
    fun sanitizeFileName(name: String, maxLength: Int = 80): String {
        val cleaned = name
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.', ' ')
        val base = if (cleaned.isEmpty()) "snapvault_media" else cleaned
        return if (base.length > maxLength) base.take(maxLength).trim() else base
    }

    fun extensionFor(url: String, fallback: String): String {
        val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")
        val filename = path.substringAfterLast('/')
        val ext = if ('.' in filename) filename.substringAfterLast('.').lowercase(Locale.ROOT) else ""
        return if (ext.matches(Regex("[a-z0-9]{2,5}"))) ext else fallback
    }

    /** Extracts the first http(s) URL found in a piece of text (shared text, clipboard). */
    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = Regex("https?://[^\\s\"'<>]+").find(text) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '}', ';')
    }
}
