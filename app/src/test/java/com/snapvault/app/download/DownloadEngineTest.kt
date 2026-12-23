package com.snapvault.app.download

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import kotlin.concurrent.thread

class DownloadEngineTest {
    private lateinit var server: ServerSocket
    private lateinit var file: File
    private val engine = DownloadEngine(OkHttpClient())
    @Before fun setup() {
        server = ServerSocket(0)
        file = File.createTempFile("snapvault-test", ".part")
    }
    @After fun cleanup() { server.close(); file.delete() }
    private fun serve(body: String, type: String) {
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val input = socket.getInputStream().bufferedReader()
                while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
                val bytes = body.toByteArray(Charsets.UTF_8)
                val out = socket.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            }
        }
    }
    private fun url() = "http://127.0.0.1:${server.localPort}/file"
    @Test fun restartsPartialFileInsteadOfAppendingUnverifiedBytes() = runBlocking {
        file.writeText("stale content")
        serve("new-media", "video/mp4")
        val result = engine.downloadDirect(url(), file, emptyMap(), 1, file.length(), { _, _ -> }, { false })
        assertEquals(9L, result)
        assertEquals("new-media", file.readText())
    }
    @Test fun rejectsHtmlErrorPageEvenWhenHttpStatusIs200() = runBlocking {
        serve("<html>blocked</html>", "text/html; charset=utf-8")
        try {
            engine.downloadDirect(url(), file, emptyMap(), 1, 0, { _, _ -> }, { false })
            fail("Expected an error for HTML")
        } catch (e: DownloadException) {
            assertTrue(e.message!!.contains("web page"))
        }
    }
}
