package com.snapvault.app.extract

import com.snapvault.app.data.db.MediaKind
import org.junit.Assert.*
import org.junit.Test

class TikTokExtractorTest {
    private val extractor = TikTokExtractor()
    private val link = "https://www.tiktok.com/@example/video/1234567890123456789"

    @Test fun universalPageProvidesActualFormats() {
        val html = """<html><script type='application/json' id='__UNIVERSAL_DATA_FOR_REHYDRATION__'>{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"statusCode":0,"itemInfo":{"itemStruct":{"desc":"Example caption","video":{"cover":"https://example.com/cover.jpg","playAddr":"https://example.com/video.mp4","bitrateInfo":[{"Bitrate":800000,"PlayAddr":{"Height":720,"DataSize":12345,"UrlList":["https://example.com/720.mp4"]}}]}}}}}}</script></html>"""
        val result = extractor.parsePage(html, link)
        assertEquals("Example caption", result.title)
        assertTrue(result.formats.any { it.label == "720p" && it.sizeBytes == 12345L })
        assertTrue(result.formats.all { it.kind == MediaKind.VIDEO })
    }

    @Test fun sigiStateProvidesVideo() {
        val html = """<script id="SIGI_STATE" type="application/json">{"ItemModule":{"1234567890123456789":{"desc":"Example","video":{"downloadAddr":"https://example.com/clip.mp4"}}}}</script>"""
        val result = extractor.parsePage(html, link)
        assertEquals("https://example.com/clip.mp4", result.formats.single().url)
        assertFalse(result.formats.single().label.contains("watermark"))
    }

    @Test fun missingDetailsReportsProblem() {
        val html = """<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">{"__DEFAULT_SCOPE__":{"webapp.app-context":{}}}</script>"""
        try { extractor.parsePage(html, link); fail("should not invent a format") }
        catch (e: ExtractException) { assertTrue(e.message!!.contains("could not obtain")) }
    }

    @Test fun rejectsLookalikeDomain() {
        assertFalse(extractor.canHandle("https://not-tiktok.com/video/123"))
        assertTrue(extractor.canHandle("https://vm.tiktok.com/abc"))
    }
}
