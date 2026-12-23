package com.snapvault.app.data.net

import android.os.Build
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client. A desktop-ish UA makes most sites serve their full
 * media pages (and avoids mobile-only redirect loops during extraction).
 */
object Http {

    const val DESKTOP_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", chain.request().header("User-Agent") ?: DESKTOP_UA)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            chain.proceed(request)
        }
        .build()

    fun get(url: String, headers: Map<String, String> = emptyMap()): Request =
        Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.get().build()

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): Request =
        Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
            header("Content-Type", "application/json")
        }.post(okhttp3.RequestBody.create(null, body)).build()

    /** Executes a GET and returns the body as text (throws on HTTP errors). */
    fun fetchText(url: String, headers: Map<String, String> = emptyMap()): String {
        client.newCall(get(url, headers)).execute().use { response: Response ->
            if (!response.isSuccessful) throw HttpException(response.code, "HTTP ${response.code} for $url")
            return response.body?.string() ?: ""
        }
    }

    class HttpException(val code: Int, message: String) : Exception(message)
}

/** Small JSON helpers on top of org.json (no extra dependency). */
object Json {
    fun org.json.JSONObject?.optStringOrNull(key: String): String? =
        this?.takeIf { it.has(key) && !it.isNull(key) }?.optString(key)?.takeIf { it.isNotEmpty() }

    fun org.json.JSONObject?.optObjectOrNull(key: String): org.json.JSONObject? =
        this?.takeIf { it.has(key) && !it.isNull(key) }?.optJSONObject(key)

    fun org.json.JSONObject?.optArrayOrNull(key: String): org.json.JSONArray? =
        this?.takeIf { it.has(key) && !it.isNull(key) }?.optJSONArray(key)
}
