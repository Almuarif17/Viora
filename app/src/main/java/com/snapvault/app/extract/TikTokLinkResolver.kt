package com.snapvault.app.extract

import com.snapvault.app.data.net.Http
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Best-effort bounded on-device short-link resolution; never forwards cookies. */
internal object TikTokLinkResolver {
    private val redirectClient by lazy {
        Http.client.newBuilder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS).build()
    }

    fun resolve(url: String): String {
        if (!TikTokLinks.isShortLink(url)) return url
        var current = url
        return try {
            repeat(4) {
                val req = Request.Builder().url(current).get().build()
                val next = redirectClient.newCall(req).execute().use { response ->
                    if (response.code !in 300..399) return url
                    TikTokLinks.safeRedirect(current, response.header("Location") ?: return url) ?: return url
                }
                if (TikTokLinks.isPost(next)) return next
                if (!TikTokLinks.isShortLink(next)) return url
                current = next
            }
            url
        } catch (_: Exception) { url }
    }
}

internal object TikTokLinks {
    private fun parse(url: String): URI? = runCatching { URI(url) }.getOrNull()?.takeIf {
        val host = it.host?.lowercase(Locale.ROOT) ?: return@takeIf false
        it.scheme.equals("https", ignoreCase = true) && it.userInfo == null && (it.port == -1 || it.port == 443) &&
            (host == "tiktok.com" || host.endsWith(".tiktok.com"))
    }
    fun isShortLink(url: String): Boolean {
        val u = parse(url) ?: return false
        val host = u.host.lowercase(Locale.ROOT)
        return host == "vm.tiktok.com" || host == "vt.tiktok.com" ||
            ((host == "www.tiktok.com" || host == "tiktok.com") && u.path.orEmpty().startsWith("/t/"))
    }
    fun isPost(url: String): Boolean {
        val u = parse(url) ?: return false
        return Regex("^/@[^/]*/(video|photo)/[0-9]+/?$", RegexOption.IGNORE_CASE).matches(u.path.orEmpty()) ||
            Regex("^/v/[0-9]+(?:\\.html)?/?$", RegexOption.IGNORE_CASE).matches(u.path.orEmpty())
    }
    fun safeRedirect(base: String, location: String): String? {
        val dest = runCatching { URI(base).resolve(location).toString() }.getOrNull() ?: return null
        return dest.takeIf { parse(it) != null }
    }
}
