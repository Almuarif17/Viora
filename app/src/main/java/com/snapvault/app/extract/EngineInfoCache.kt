package com.snapvault.app.extract

import android.content.Context
import java.io.File
import java.security.MessageDigest

/** Short-lived app-private info. Never use cached signed URLs for queued work after TTL. */
object EngineInfoCache {
    private const val TTL_MS = 3 * 60 * 1000L
    private fun directory(context: Context) = File(context.cacheDir, "engine-info")
    private fun file(context: Context, url: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory(context), "$hash.json")
    }
    fun put(context: Context, url: String, json: String) {
        val dir = directory(context)
        dir.mkdirs()
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > TTL_MS }?.forEach { it.delete() }
        val target = file(context, url)
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeText(json, Charsets.UTF_8)
        check(tmp.renameTo(target))
    }
    fun get(context: Context, url: String): File? {
        val f = file(context, url)
        val age = System.currentTimeMillis() - f.lastModified()
        return if (f.isFile && age in 0..TTL_MS) f else { f.delete(); null }
    }
    fun remove(context: Context, url: String) { file(context, url).delete() }
}
