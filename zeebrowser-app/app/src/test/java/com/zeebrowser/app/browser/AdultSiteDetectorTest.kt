package com.zeebrowser.app.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdultSiteDetectorTest {

    @Test
    fun `detects adult hosts and RTA meta tags`() {
        assertTrue(AdultSiteDetector.isAdultHost("https://www.pornhub.com/view_video.php?viewkey=123"))
        assertTrue(AdultSiteDetector.isAdultHost("https://media.redgifs.com/watch/test"))
        assertFalse(AdultSiteDetector.isAdultHost("https://en.wikipedia.org/wiki/Cell_biology"))

        assertTrue(AdultSiteDetector.isAdultMetaHtml("RTA-5042-1996-1400-1577-RTA"))
        assertTrue(AdultSiteDetector.isAdultMetaHtml("adult"))
        assertFalse(AdultSiteDetector.isAdultMetaHtml("general"))
    }
}
