package com.snapvault.app.extract

import android.content.Context
import android.util.AtomicFile
import com.snapvault.app.R
import java.io.File
import java.security.MessageDigest

/** Replace only the exact original library bundle; never overwrite a user-updated engine. */
internal object EngineBundle {
    private const val ORIGINAL_SHA256 = "89a0d9058ea9018e380b7771898ff46e393a1986dcd13fef331693c87ce1fca4"
    private const val BUNDLED_SHA256 = "64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"
    private var checked = false

    fun upgradeStockIfNeeded(context: Context) {
        if (checked) return
        val target = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
        if (!target.isFile) { checked = true; return } // Wrapper initializes from the packaged resource.
        if (digest(target.inputStream()) != ORIGINAL_SHA256) { checked = true; return }
        // Read and verify the resource before touching the existing engine.
        val bytes = context.resources.openRawResource(R.raw.ytdlp).use { it.readBytes() }
        check(digest(bytes.inputStream()) == BUNDLED_SHA256) { "Bundled extractor integrity check failed" }
        val atomic = AtomicFile(target)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        checked = true
    }
    private fun digest(input: java.io.InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        input.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = stream.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
