package com.webdeck.launcher

import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppItem
import com.webdeck.launcher.ui.webapp.UserAgentHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun normalizeUrl_addsHttpsForDomains() {
        assertEquals("https://github.com", UrlUtils.normalizeUrl("github.com"))
        assertEquals("https://notion.so/docs", UrlUtils.normalizeUrl("  notion.so/docs  "))
    }

    @Test
    fun normalizeUrl_preservesHttpAndLocalhost() {
        assertEquals("http://localhost:3000", UrlUtils.normalizeUrl("localhost:3000"))
        assertEquals("http://192.168.0.12:8080/app", UrlUtils.normalizeUrl("192.168.0.12:8080/app"))
        assertEquals("http://example.com", UrlUtils.normalizeUrl("http://example.com"))
    }

    @Test
    fun normalizeUrl_rejectsUnsafeSchemes() {
        assertEquals("", UrlUtils.normalizeUrl("javascript:alert(1)"))
        assertEquals("", UrlUtils.normalizeUrl("file:///etc/passwd"))
        assertEquals("", UrlUtils.normalizeUrl("content://com.android.contacts/data"))
        assertEquals("", UrlUtils.normalizeUrl("   "))
    }

    @Test
    fun isValidWebUrl_validatesHostsProperly() {
        assertTrue(UrlUtils.isValidWebUrl("chatgpt.com"))
        assertTrue(UrlUtils.isValidWebUrl("https://m.map.naver.com"))
        assertTrue(UrlUtils.isValidWebUrl("localhost:5173"))
        assertFalse(UrlUtils.isValidWebUrl("not-a-domain"))
        assertFalse(UrlUtils.isValidWebUrl("javascript:void(0)"))
        assertFalse(UrlUtils.isValidWebUrl(""))
    }

    @Test
    fun suggestAppName_extractsCleanTitle() {
        assertEquals("Github", UrlUtils.suggestAppName("https://github.com"))
        assertEquals("Naver", UrlUtils.suggestAppName("https://m.naver.com"))
        assertEquals("Wikipedia", UrlUtils.suggestAppName("https://ko.m.wikipedia.org"))
    }

    @Test
    fun buildFaviconUrl_skipsLocalhostAndBuildsForPublicDomains() {
        assertNull(UrlUtils.buildFaviconUrl("http://localhost:3000"))
        assertNull(UrlUtils.buildFaviconUrl("http://192.168.1.5:8080"))
        assertEquals(
            "https://www.google.com/s2/favicons?domain=github.com&sz=128",
            UrlUtils.buildFaviconUrl("https://www.github.com/android")
        )
    }

    @Test
    fun webAppItem_serializationRoundTrip() {
        val json = Json { encodeDefaults = true }
        val original = WebAppItem(
            id = "test-1",
            name = "My WebApp",
            url = "https://example.com",
            desktopMode = true,
            fullScreenImmersive = true
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<WebAppItem>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun userAgentHelper_removesWebViewToken() {
        val sample = "Mozilla/5.0 (Linux; Android 15; Pixel 9; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
        val cleaned = UserAgentHelper.buildMobileUserAgent(sample)
        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0 "))
    }
}
