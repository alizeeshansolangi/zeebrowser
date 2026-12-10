package com.zeebrowser.app.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserScriptMatcherTest {

    @Test
    fun `matches wildcard all urls and domain patterns`() {
        assertTrue(UserScriptMatcher.matchesUrl("*://*/*", "https://example.com/watch?v=1"))
        assertTrue(UserScriptMatcher.matchesUrl("*://*.youtube.com/*", "https://m.youtube.com/watch?v=abc"))
        assertFalse(UserScriptMatcher.matchesUrl("*://*.youtube.com/*", "https://example.org/watch"))
        assertFalse(UserScriptMatcher.matchesUrl("*://*/*", "about:home"))
    }
}
