package com.snapvault.app.extract

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Picks the right extractor for a URL. Order matters: specific sites first,
 * the generic page-scraper last. New sites are added by dropping one more
 * MediaExtractor into this list.
 */
class ExtractorRegistry(private val context: Context) {

    private val extractors: List<MediaExtractor> = listOf(
        YouTubeExtractor(),
        FacebookExtractor(),
        InstagramExtractor(),
        TikTokExtractor(),
        TwitterExtractor(),
        SoundCloudExtractor(),
        VimeoExtractor(),
        RedditExtractor(),
        GenericExtractor()
    )

    fun extractorFor(url: String): MediaExtractor =
        extractors.firstOrNull { it.canHandle(url) } ?: GenericExtractor()

    suspend fun extract(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val extractor = extractorFor(url)
        // Prefer the maintained engine on supported social sites; keep the
        // existing parser as a fallback when initialization/extraction fails.
        var engineError: String? = null
        if (extractor !is GenericExtractor) {
            // Resolve TikTok short links via Android networking first; if it fails,
            // preserve the original path and let yt-dlp try normally.
            val resolved = if (extractor is TikTokExtractor) TikTokLinkResolver.resolve(url) else url
            try { return@withContext YtDlpExtractor(context).extract(resolved) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                // Never include shared URLs (which can contain private tokens) in UI errors.
                if (resolved != url) {
                    try { return@withContext YtDlpExtractor(context).extract(url) }
                    catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { /* retain the first error */ }
                }
                engineError = e.message?.lineSequence()
                    ?.firstOrNull { it.contains("ERROR", ignoreCase = true) }
                    ?.replace(Regex("https?://\\S+"), "[link]")?.take(250)
            }
        }
        try {
            extractor.extract(url)
        } catch (e: ExtractException) {
            val detail = engineError
            if (extractor is TikTokExtractor && !detail.isNullOrBlank()) {
                throw ExtractException("${e.message} Engine detail: $detail")
            }
            throw e
        } catch (e: Exception) {
            // One site's parser failing should not kill the whole flow: fall back
            // to the generic scraper before giving up.
            if (extractor !is GenericExtractor) {
                runCatching { GenericExtractor().extract(url) }
                    .getOrElse { throw ExtractException(e.message ?: "Could not extract media from this link") }
            } else {
                throw ExtractException(e.message ?: "Could not extract media from this link")
            }
        }
    }
}
