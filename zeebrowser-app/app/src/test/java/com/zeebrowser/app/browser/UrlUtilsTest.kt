package com.zeebrowser.app.browser

import com.zeebrowser.app.data.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun `resolves domains, full urls, local hosts, and search queries`() {
        assertEquals("https://github.com", UrlUtils.resolveInputToUrl("github.com", SearchEngine.GOOGLE))
        assertEquals("http://localhost:8080/test", UrlUtils.resolveInputToUrl("localhost:8080/test", SearchEngine.GOOGLE))
        assertEquals("https://www.google.com/search?q=android+rust", UrlUtils.resolveInputToUrl("android rust", SearchEngine.GOOGLE))
        assertEquals("about:home", UrlUtils.resolveInputToUrl("  ", SearchEngine.DUCKDUCKGO))
    }

    @Test
    fun `strips tracking parameters while keeping functional query parameters`() {
        val (cleaned1, count1) = UrlUtils.stripTrackingParams(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=track123&utm_source=share"
        )
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", cleaned1)
        assertEquals(2, count1)

        val (cleaned2, count2) = UrlUtils.stripTrackingParams(
            "https://example.com/article?fbclid=IwAR0xyz&igshid=abc"
        )
        assertEquals("https://example.com/article", cleaned2)
        assertEquals(2, count2)
    }

    @Test
    fun `formats bytes and eta cleanly`() {
        assertEquals("512 B", UrlUtils.formatBytes(512L))
        assertEquals("1.5 MB", UrlUtils.formatBytes(1572864L))
        assertEquals("1m 5s", UrlUtils.formatEta(65L))
    }
}
