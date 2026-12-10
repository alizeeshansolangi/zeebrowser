package com.zeebrowser.app.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockerEngineTest {

    @Test
    fun `blocks known ad network domains and subdomains`() {
        assertTrue(AdBlockerEngine.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "example.com"))
        assertTrue(AdBlockerEngine.shouldBlock("https://cdn.popads.net/pop.js", "movies.example.org"))
        assertTrue(AdBlockerEngine.shouldBlock("https://sub.doubleclick.net/pixel", "news.com"))
    }

    @Test
    fun `allows first party host and safe media cdns`() {
        assertFalse(AdBlockerEngine.shouldBlock("https://example.com/assets/app.js", "example.com"))
        assertFalse(AdBlockerEngine.shouldBlock("https://rr3---sn-4g5e6nsy.googlevideo.com/videoplayback", "youtube.com"))
        assertFalse(AdBlockerEngine.shouldBlock("https://video.cdninstagram.com/v/video.mp4", "instagram.com"))
    }

    @Test
    fun `blocks third party vast and popunder paths`() {
        assertTrue(AdBlockerEngine.shouldBlock("https://ads-partner.unknown.org/vast.xml?id=12", "streaming.site"))
        assertFalse(AdBlockerEngine.shouldBlock("https://streaming.site/pagead/something", "streaming.site"))
    }

    @Test
    fun `allows redgifs and parses hosts and adblock custom lists`() {
        assertFalse(AdBlockerEngine.shouldBlock("https://api.redgifs.com/v2/gifs/abc", "reddit.com"))
        val rawList = """
            # comment
            0.0.0.0 badtracker.example
            ||annoying-pop.net^
        """.trimIndent()
        val parsed = AdBlockerEngine.parseBlocklistText(rawList)
        assertTrue(parsed.contains("badtracker.example"))
        assertTrue(parsed.contains("annoying-pop.net"))
        AdBlockerEngine.setCustomDomains(parsed)
        assertTrue(AdBlockerEngine.shouldBlock("https://sub.badtracker.example/js", "news.com"))
        AdBlockerEngine.setCustomDomains(emptySet())
    }
}
