package com.zeebrowser.app.browser

import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSnifferEngineTest {

    @Test
    fun `classifies HLS, DASH, direct video, audio, and archive files`() {
        assertEquals(MediaType.VIDEO_HLS, MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/master.m3u8?token=abc"))
        assertEquals(MediaType.VIDEO_DASH, MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/manifest.mpd"))
        assertEquals(MediaType.VIDEO_DIRECT, MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/movie_1080p.mp4"))
        assertEquals(MediaType.AUDIO, MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/track.mp3"))
        assertEquals(MediaType.FILE, MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/ubuntu-24.04.iso"))
    }

    @Test
    fun `ignores images, stylesheets, scripts, and raw hls ts segments`() {
        assertNull(MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/thumb.jpg"))
        assertNull(MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/styles.css"))
        assertNull(MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/seg-0012.ts"))
        assertNull(MediaSnifferEngine.classifyMediaUrl("https://cdn.test.com/chunk-04.m4s"))
    }

    @Test
    fun `extractResolutionFromUrl and formatDuration handle reddit and standard urls`() {
        assertEquals("480p", MediaSnifferEngine.extractResolutionFromUrl("https://packaged-media.redd.it/abc123/pb/m2-res_480p.mp4"))
        assertEquals("1280p", MediaSnifferEngine.extractResolutionFromUrl("https://packaged-media.redd.it/abc123/pb/m2-res_1280p.mp4"))
        assertEquals("720p", MediaSnifferEngine.extractResolutionFromUrl("https://v.redd.it/xyz/DASH_720.mp4"))
        assertEquals("0:15", MediaSnifferEngine.formatDuration(15.2))
        assertEquals("1:02:05", MediaSnifferEngine.formatDuration(3725.0))
        assertNull(MediaSnifferEngine.formatDuration(-1.0))
    }

    @Test
    fun `groups reddit variants into one card with real title and sorted resolutions`() {
        val v360 = DetectedMedia(
            url = "https://packaged-media.redd.it/vid999/pb/m2-res_360p.mp4",
            title = "m2-res_360p.mp4",
            mediaType = MediaType.VIDEO_DIRECT,
            detectedAt = 100L
        )
        val v480 = DetectedMedia(
            url = "https://packaged-media.redd.it/vid999/pb/m2-res_480p.mp4",
            title = "This is Malaysia cosplay",
            thumbnailUrl = "https://preview.redd.it/thumb999.jpg",
            durationSec = 28.0,
            isPlaying = true,
            isVisible = true,
            mediaType = MediaType.VIDEO_DIRECT,
            detectedAt = 110L
        )
        val v1280 = DetectedMedia(
            url = "https://packaged-media.redd.it/vid999/pb/m2-res_1280p.mp4",
            title = "m2-res_1280p.mp4",
            mediaType = MediaType.VIDEO_DIRECT,
            detectedAt = 120L
        )

        val l1 = MediaSnifferEngine.deduplicateAndAdd(emptyList(), v360)
        val l2 = MediaSnifferEngine.deduplicateAndAdd(l1, v480)
        val l3 = MediaSnifferEngine.deduplicateAndAdd(l2, v1280)

        assertEquals(1, l3.size)
        val grouped = l3.first()
        assertEquals("This is Malaysia cosplay", grouped.title)
        assertEquals("https://preview.redd.it/thumb999.jpg", grouped.thumbnailUrl)
        assertTrue(grouped.isPlaying)
        assertEquals(3, grouped.variants.size)
        assertEquals("1280p", grouped.variants[0].label)
        assertEquals("480p", grouped.variants[1].label)
        assertEquals("360p", grouped.variants[2].label)
    }

    @Test
    fun `prioritizes playing and visible items above background items`() {
        val background = DetectedMedia(
            url = "https://a.com/old.mp4",
            mediaType = MediaType.VIDEO_DIRECT,
            detectedAt = 500L
        )
        val playing = DetectedMedia(
            url = "https://b.com/live.mp4",
            mediaType = MediaType.VIDEO_DIRECT,
            isPlaying = true,
            isVisible = true,
            detectedAt = 100L
        )

        val list = MediaSnifferEngine.deduplicateAndAdd(listOf(background), playing)
        assertEquals(2, list.size)
        assertEquals("https://b.com/live.mp4", list[0].url)
    }
}
