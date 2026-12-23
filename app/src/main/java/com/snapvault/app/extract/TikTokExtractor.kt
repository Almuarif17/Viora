package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import com.snapvault.app.data.net.Http
import com.snapvault.app.data.net.Json.optArrayOrNull
import com.snapvault.app.data.net.Json.optObjectOrNull
import com.snapvault.app.data.net.Json.optStringOrNull
import org.json.JSONObject

/** Best-effort public TikTok video-page parser. It does not bypass login or challenges. */
class TikTokExtractor : MediaExtractor {
    override val name = "TikTok"
    override fun canHandle(url: String): Boolean = try {
        val host = java.net.URI(url).host?.lowercase() ?: ""
        host == "tiktok.com" || host.endsWith(".tiktok.com")
    } catch (_: Exception) { false }

    override suspend fun extract(url: String): MediaInfo {
        val html = try {
            Http.fetchText(url, mapOf("Referer" to "https://www.tiktok.com/"))
        } catch (e: Http.HttpException) {
            throw ExtractException("TikTok could not open this link (HTTP ${e.code}). The post may be unavailable or TikTok may be blocking the request.")
        }
        return parsePage(html, url)
    }

    internal fun parsePage(html: String, pageUrl: String): MediaInfo {
        val universal = scriptJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
        val detail = universal?.optObjectOrNull("__DEFAULT_SCOPE__")?.optObjectOrNull("webapp.video-detail")
        val code = detail?.optInt("statusCode", 0) ?: 0
        if (code != 0) throw ExtractException("TikTok reports that this video is unavailable (status $code).")
        var item = detail?.optObjectOrNull("itemInfo")?.optObjectOrNull("itemStruct")
        if (item == null) {
            val sigi = scriptJson(html, "SIGI_STATE") ?: scriptJson(html, "sigi-persisted-data")
            val items = sigi?.optObjectOrNull("ItemModule")
            val id = Regex("/(?:video|photo)/(\\d+)").find(pageUrl)?.groupValues?.get(1)
            item = if (id != null) items?.optObjectOrNull(id) else null
            if (item == null && items != null) {
                val keys = items.keys()
                if (keys.hasNext()) item = items.optObjectOrNull(keys.next())
            }
        }
        if (item == null) {
            val next = scriptJson(html, "__NEXT_DATA__")
            val props = next?.optObjectOrNull("props")?.optObjectOrNull("pageProps")
            val info = props?.optObjectOrNull("videoData")?.optObjectOrNull("itemInfo")
            item = info?.optObjectOrNull("itemStruct") ?: info
        }
        val video = item?.optObjectOrNull("video")
            ?: throw ExtractException("SnapVault could not obtain video details from TikTok for this link. The cause is not yet known.")
        val formats = mutableListOf<MediaFormat>()
        val seen = mutableSetOf<String>()
        val headers = mapOf("Referer" to "https://www.tiktok.com/", "User-Agent" to Http.DESKTOP_UA)
        fun add(candidate: String?, label: String, size: Long? = null) {
            val link = candidate?.trim() ?: return
            val uri = runCatching { java.net.URI(link) }.getOrNull()
            if (uri?.scheme !in listOf("http", "https") || uri?.host.isNullOrBlank() || !seen.add(link)) return
            formats += MediaFormat(label, link, MediaKind.VIDEO, "mp4", sizeBytes = size?.takeIf { it > 0 }, headers = headers)
        }
        video.optArrayOrNull("bitrateInfo")?.let { bitrates ->
            for (i in 0 until bitrates.length()) {
                val b = bitrates.optJSONObject(i) ?: continue
                val addr = b.optObjectOrNull("PlayAddr") ?: continue
                val list = addr.optArrayOrNull("UrlList") ?: continue
                val height = addr.optInt("Height", 0)
                val bitrate = b.optInt("Bitrate", 0)
                val label = when { height > 0 -> "${height}p"; bitrate > 0 -> "Video · ${bitrate / 1000} kbps"; else -> "Video" }
                for (j in 0 until list.length()) {
                    val candidate = list.optString(j)
                    if (candidate.startsWith("https://") || candidate.startsWith("http://")) {
                        add(candidate, label, addr.optLong("DataSize", 0)); break
                    }
                }
            }
        }
        add(video.optStringOrNull("downloadAddr"), "Video download")
        add(video.optObjectOrNull("download")?.optStringOrNull("url"), "Video download")
        add(video.optStringOrNull("playAddr"), "Video playback")
        if (formats.isEmpty()) throw ExtractException("TikTok returned video details but no downloadable video URL. This format or post is not supported yet.")
        return MediaInfo(item?.optStringOrNull("desc") ?: "TikTok video", video.optStringOrNull("cover"), name, pageUrl, formats)
    }

    private fun scriptJson(html: String, id: String): JSONObject? {
        val pattern = Regex("<script\\b(?=[^>]*\\bid\\s*=\\s*['\"]${Regex.escape(id)}['\"])[^>]*>(.*?)</script\\s*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val raw = pattern.find(html)?.groupValues?.get(1) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }
}
