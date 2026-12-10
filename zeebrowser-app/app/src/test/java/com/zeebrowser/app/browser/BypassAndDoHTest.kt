package com.zeebrowser.app.browser

import com.zeebrowser.app.download.DoHDns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class BypassAndDoHTest {
    @Test
    fun sanitizeUserAgentStripsWebViewMarkers() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
        val cleaned = WebViewDoHInterceptor.sanitizeUserAgent(raw)
        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            cleaned
        )
        val nonMobile = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36"
        assertTrue(WebViewDoHInterceptor.sanitizeUserAgent(nonMobile).contains("Mobile"))
    }

    @Test
    fun extractMimeAndCharsetHandlesHtmlJsonAndVideo() {
        val (htmlMime, htmlCharset) = WebViewDoHInterceptor.extractMimeAndCharset("text/html; charset=ISO-8859-1", "https://example.com/")
        assertEquals("text/html", htmlMime)
        assertEquals("ISO-8859-1", htmlCharset)

        val (jsonMime, jsonCharset) = WebViewDoHInterceptor.extractMimeAndCharset("application/json", "https://api.redgifs.com/v2/gifs")
        assertEquals("application/json", jsonMime)
        assertEquals("utf-8", jsonCharset)

        val (mp4Mime, mp4Charset) = WebViewDoHInterceptor.extractMimeAndCharset("", "https://media.redgifs.com/clip.mp4?token=123")
        assertEquals("video/mp4", mp4Mime)
        assertNull(mp4Charset)

        val (hlsMime, hlsCharset) = WebViewDoHInterceptor.extractMimeAndCharset("application/vnd.apple.mpegurl", "https://v.redd.it/abc/HLSPlaylist.m3u8")
        assertEquals("application/vnd.apple.mpegurl", hlsMime)
        assertEquals("utf-8", hlsCharset)
    }

    @Test
    fun httpReasonPhrasesAreNonBlank() {
        listOf(200, 206, 302, 403, 404, 500, 599).forEach { code ->
            assertTrue(WebViewDoHInterceptor.httpReasonPhrase(code).isNotBlank())
        }
    }

    @Test
    fun parseHostPortValidatesProxyEndpoints() {
        assertEquals("127.0.0.1" to 8118, BrowserProxyManager.parseHostPort("127.0.0.1:8118"))
        assertEquals("10.0.0.2" to 8080, BrowserProxyManager.parseHostPort("http://10.0.0.2:8080/"))
        assertNull(BrowserProxyManager.parseHostPort("127.0.0.1"))
        assertNull(BrowserProxyManager.parseHostPort("127.0.0.1:99999"))
        assertNull(BrowserProxyManager.parseHostPort(""))
    }

    @Test
    fun parseDnsJsonIpsPrefersIpv4OverIpv6AndIgnoresCname() {
        val json = """
            {
              "Status": 0,
              "Answer": [
                {"name": "media.redgifs.com.", "type": 5, "data": "cdn.redgifs.com."},
                {"name": "cdn.redgifs.com.", "type": 28, "data": "2606:4700::1"},
                {"name": "cdn.redgifs.com.", "type": 1, "data": "104.22.10.50"},
                {"name": "cdn.redgifs.com.", "type": 1, "data": "104.22.11.50"}
              ]
            }
        """.trimIndent()
        assertEquals(listOf("104.22.10.50", "104.22.11.50"), DoHDns.parseDnsJsonIps(json))

        val ipv6Only = """{"Answer": [{"type": 28, "data": "2606:4700::1"}]}"""
        assertEquals(listOf("2606:4700::1"), DoHDns.parseDnsJsonIps(ipv6Only))
    }

    @Test
    fun sinkholeAndPrivateAddressDetectionWorks() {
        assertTrue(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0))))
        assertTrue(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))))
        assertTrue(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))))
        assertTrue(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 1))))
        assertFalse(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(151.toByte(), 101, 1, 140.toByte()))))
        assertFalse(WebViewDoHInterceptor.isSinkholeOrPrivateAddress(InetAddress.getByAddress(byteArrayOf(104, 22, 10, 50))))
    }

    @Test
    fun mainFrameRedirectHtmlEscapesTargetUrlSafely() {
        val html = WebViewDoHInterceptor.buildMainFrameRedirectHtml("https://www.pornhub.com/view_video.php?viewkey=123")
        assertTrue(html.contains("location.replace(\"https://www.pornhub.com/view_video.php?viewkey=123\")"))
    }
}
