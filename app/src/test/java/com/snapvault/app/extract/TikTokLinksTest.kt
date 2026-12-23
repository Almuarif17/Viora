package com.snapvault.app.extract

import org.junit.Assert.*
import org.junit.Test

class TikTokLinksTest {
    @Test fun recognizesShortAndCanonicalLinks() {
        assertTrue(TikTokLinks.isShortLink("https://vm.tiktok.com/ZABC/"))
        assertTrue(TikTokLinks.isShortLink("https://www.tiktok.com/t/ZABC/"))
        assertTrue(TikTokLinks.isPost("https://www.tiktok.com/@creator/video/123456?_r=1"))
        assertTrue(TikTokLinks.isPost("https://www.tiktok.com/@creator/photo/123456"))
        assertTrue(TikTokLinks.isPost("https://www.tiktok.com/@/video/123456"))
        assertFalse(TikTokLinks.isPost("https://www.tiktok.com/"))
    }
    @Test fun redirectsCannotLeaveTrustedHttpsTikTokHosts() {
        val base = "https://vm.tiktok.com/ZABC/"
        assertNotNull(TikTokLinks.safeRedirect(base, "https://www.tiktok.com/@person/video/123?source=share"))
        assertNull(TikTokLinks.safeRedirect(base, "https://tiktok.com.evil.example/thing"))
        assertNull(TikTokLinks.safeRedirect(base, "http://www.tiktok.com/@person/video/123"))
        assertNull(TikTokLinks.safeRedirect(base, "https://127.0.0.1/"))
        assertNull(TikTokLinks.safeRedirect(base, "https://www.tiktok.com:8080/"))
    }
}
