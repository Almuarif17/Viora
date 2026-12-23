package com.snapvault.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.snapvault.app.BuildConfig
import com.snapvault.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Public GitHub releases only. Numeric x.y.z tags, optionally prefixed v. */
data class UpdateRelease(val version: String, val notes: String, val apkUrl: String)
object UpdateChecker {
    suspend fun check(repo: String): UpdateRelease? = withContext(Dispatchers.IO) {
        require(repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) { "Set a GitHub repository as owner/name" }
        val root = JSONObject(Http.fetchText("https://api.github.com/repos/$repo/releases/latest"))
        val version = root.getString("tag_name").removePrefix("v")
        if (!isNewer(version, BuildConfig.VERSION_NAME)) return@withContext null
        val assets = root.getJSONArray("assets")
        val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", true) } ?: return@withContext null
        val url = asset.getString("browser_download_url")
        require(Uri.parse(url).let { it.scheme == "https" && it.host == "github.com" && it.path?.startsWith("/$repo/releases/download/") == true }) { "Unexpected release URL" }
        UpdateRelease(version, root.optString("body"), url)
    }
    /** A "-suffix" on the installed version is ignored, so 1.0.6-lab counts as 1.0.6. */
    internal fun isNewer(release: String, installed: String): Boolean {
        val actual = release.split('.').map { it.toIntOrNull() ?: return false }
        val current = installed.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        return (0 until maxOf(actual.size, current.size)).firstNotNullOfOrNull { i ->
            val cmp = actual.getOrElse(i) { 0 }.compareTo(current.getOrElse(i) { 0 })
            if (cmp == 0) null else cmp > 0
        } ?: false
    }
    suspend fun download(context: Context, release: UpdateRelease): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "update.apk")
        val temporary = File(dir, "update.part")
        try {
            Http.client.newCall(Http.get(release.apkUrl)).execute().use { response ->
                check(response.isSuccessful) { "Download failed (HTTP ${response.code})" }
                val body = response.body ?: error("Empty APK")
                require(body.contentLength() <= 300L * 1024 * 1024) { "APK too large" }
                body.byteStream().use { input -> temporary.outputStream().use { out ->
                    val buf = ByteArray(65536); var count = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; count += n; require(count <= 300L * 1024 * 1024); out.write(buf, 0, n) }
                } }
            }
            val info = context.packageManager.getPackageArchiveInfo(temporary.absolutePath, 0)
            require(info?.packageName == context.packageName) { "APK package name does not match" }
            if (file.exists()) file.delete()
            check(temporary.renameTo(file)) { "Could not save update" }
            file
        } finally { temporary.delete() }
    }
    fun install(context: Context, file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
