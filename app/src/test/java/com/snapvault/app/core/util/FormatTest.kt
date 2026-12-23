package com.snapvault.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {
    @Test fun extensionUsesPathNotHostnameOrQuery() {
        assertEquals("", Format.extensionFor("https://example.com", ""))
        assertEquals("", Format.extensionFor("https://example.com/path", ""))
        assertEquals("mp4", Format.extensionFor("https://example.com/video.MP4?name=x.jpg", ""))
        assertEquals("jpg", Format.extensionFor("https://example.com/a.jpg#fragment", ""))
    }
    @Test fun extractsSharedLinkWithoutTrailingPunctuation() {
        assertEquals("https://example.com/v/123", Format.firstUrl("Watch: https://example.com/v/123)."))
        assertNull(Format.firstUrl("No link"))
    }
}
