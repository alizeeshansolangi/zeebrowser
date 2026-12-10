package com.zeebrowser.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamExtractorTest {

    @Test
    fun `extracts video ids from watch, mobile, shorts, and youtu_be urls`() {
        assertTrue(YouTubeStreamExtractor.isYouTubeVideoUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s"))
        assertEquals("abc123XYZ", YouTubeStreamExtractor.extractVideoId("https://youtube.com/shorts/abc123XYZ?feature=share"))
        assertEquals("dQw4w9WgXcQ", YouTubeStreamExtractor.extractVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(YouTubeStreamExtractor.isYouTubeVideoUrl("https://m.youtube.com/feed/subscriptions"))
        assertNull(YouTubeStreamExtractor.extractVideoId("https://www.reddit.com/r/all"))
    }
}
