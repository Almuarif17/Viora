package com.snapvault.app.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.util.concurrent.atomic.AtomicLong

class PausedException : Exception("Paused")

/**
 * The download workhorse.
 *
 * Direct files: probed for length, then fetched with N parallel Range
 * requests written into one file — fast, and resumable because ranges are
 * contiguous (a resume simply re-plans the ranges after the bytes we have).
 *
 * HLS (.m3u8): the best variant is picked, segments are fetched and appended
 * into a single MPEG-TS file.
 */
class DownloadEngine(private val client: OkHttpClient) {

    /**
     * @param startFrom bytes already on disk (resume)
     * @param onProgress (downloadedSoFar, totalOrMinusOne)
     * @param isPaused polled between chunks; throw [PausedException] semantics
     */
    suspend fun downloadDirect(
        url: String,
        dest: File,
        headers: Map<String, String>,
        threads: Int,
        startFrom: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isPaused: () -> Boolean
    ): Long {
        // Until validators are persisted with the partial file, a resumed URL may
        // point to changed bytes. Restart rather than silently corrupting media.
        dest.parentFile?.mkdirs()
        val already = 0L
        val request = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
            header("Accept-Encoding", "identity")
        }.get().build()
        client.newCall(request).execute().use { r ->
            if (r.code != 200) throw DownloadException("Server returned HTTP ${r.code}")
            val type = r.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            if (type == "text/html" || type == "application/xhtml+xml") {
                throw DownloadException("The server returned a web page instead of a media file")
            }
            val body = r.body ?: throw DownloadException("Empty response body")
            val total = body.contentLength().takeIf { it >= 0 } ?: -1
            var downloaded = already
            RandomAccessFile(dest, "rw").use { file ->
                file.setLength(already)
                file.seek(already)
                val buffer = ByteArray(64 * 1024)
                val input = body.byteStream()
                while (true) {
                    if (isPaused()) throw PausedException()
                    val read = input.read(buffer)
                    if (read < 0) break
                    file.write(buffer, 0, read)
                    downloaded += read
                    onProgress(downloaded, total)
                }
            }
            if (downloaded == 0L) throw DownloadException("The server returned an empty file")
            if (total >= 0 && downloaded != total) throw DownloadException("Incomplete download")
            return downloaded
        }
    }

    /** Downloads an HLS stream into a single .ts file. Returns bytes written. */
    suspend fun downloadHls(
        masterUrl: String,
        dest: File,
        headers: Map<String, String>,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isPaused: () -> Boolean
    ): Long {
        dest.parentFile?.mkdirs()
        var playlistUrl = masterUrl
        var playlist = fetchText(playlistUrl, headers)

        // Master playlist -> pick the highest-bandwidth variant (one level deep).
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            val variant = pickBestVariant(playlist, playlistUrl)
                ?: throw DownloadException("No playable variant in this stream")
            playlistUrl = variant
            playlist = fetchText(playlistUrl, headers)
            if (playlist.contains("#EXT-X-STREAM-INF")) {
                val nested = pickBestVariant(playlist, playlistUrl)
                    ?: throw DownloadException("No playable variant in this stream")
                playlistUrl = nested
                playlist = fetchText(playlistUrl, headers)
            }
        }

        if (playlist.contains("#EXT-X-KEY") || playlist.contains("#EXT-X-MAP") ||
            playlist.contains("#EXT-X-BYTERANGE") || !playlist.contains("#EXT-X-ENDLIST")) {
            throw DownloadException("This encrypted, fragmented, byte-range, or live stream is not supported")
        }

        val segments = mutableListOf<String>()
        var initSegment: String? = null
        var expectInit = false
        for (line in playlist.lines()) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("#EXT-X-MAP:") -> {
                    expectInit = true
                }
                trimmed.startsWith("#") -> Unit
                trimmed.isNotEmpty() -> {
                    val absolute = resolve(playlistUrl, trimmed)
                    if (expectInit) {
                        initSegment = absolute
                        expectInit = false
                    } else {
                        segments += absolute
                    }
                }
            }
        }
        if (segments.isEmpty()) throw DownloadException("No segments found in this stream")

        var written = 0L
        dest.outputStream().use { out ->
            initSegment?.let { init ->
                written += copyUrlTo(init, headers, out, isPaused)
            }
            segments.forEach { segment ->
                if (isPaused()) throw PausedException()
                written += copyUrlTo(segment, headers, out, isPaused)
                // Total size is unknown for HLS; report bytes only.
                onProgress(written, -1)
            }
        }
        return written
    }

    private fun copyUrlTo(url: String, headers: Map<String, String>, out: java.io.OutputStream, isPaused: () -> Boolean): Long {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw DownloadException("Segment failed (HTTP ${response.code})")
            val body = response.body ?: throw DownloadException("Empty segment")
            val buffer = ByteArray(64 * 1024)
            var count = 0L
            while (true) {
                if (isPaused()) throw PausedException()
                val read = body.byteStream().read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                count += read
            }
            return count
        }
    }

    private fun pickBestVariant(playlist: String, baseUrl: String): String? {
        var bestBandwidth = -1L
        var bestUrl: String? = null
        val lines = playlist.lines()
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val next = lines.getOrNull(i + 1)?.trim().orEmpty()
                if (next.isNotEmpty() && !next.startsWith("#") && bandwidth > bestBandwidth) {
                    bestBandwidth = bandwidth
                    bestUrl = resolve(baseUrl, next)
                }
            }
        }
        return bestUrl
    }

    private fun probeTotal(url: String, headers: Map<String, String>): Long {
        // 1) HEAD
        val head = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.head().build()
        runCatching {
            client.newCall(head).execute().use { response ->
                if (response.isSuccessful) {
                    response.header("Content-Length")?.toLongOrNull()?.let { return it }
                }
            }
        }
        // 2) Range probe
        val probe = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
            header("Range", "bytes=0-0")
        }.get().build()
        runCatching {
            client.newCall(probe).execute().use { response ->
                val contentRange = response.header("Content-Range") ?: return@use
                // "bytes 0-0/12345"
                contentRange.substringAfterLast('/').toLongOrNull()?.let { return it }
            }
        }
        return -1
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw DownloadException("Stream request failed (HTTP ${response.code})")
            return response.body?.string() ?: throw DownloadException("Empty stream response")
        }
    }

    private fun resolve(base: String, candidate: String): String =
        try {
            URI(base).resolve(candidate).toString()
        } catch (_: Exception) {
            candidate
        }
}

class DownloadException(message: String) : Exception(message)
