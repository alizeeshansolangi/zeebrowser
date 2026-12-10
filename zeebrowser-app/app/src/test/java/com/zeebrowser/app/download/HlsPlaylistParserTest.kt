package com.zeebrowser.app.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistParserTest {

    @Test
    fun `parses master playlist and sorts variants by bandwidth descending`() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080
            https://cdn.example.com/1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            720p/index.m3u8
        """.trimIndent()

        assertTrue(HlsPlaylistParser.isMasterPlaylist(master))
        val variants = HlsPlaylistParser.parseMasterPlaylist("https://example.com/video/master.m3u8", master)
        assertEquals(3, variants.size)
        assertEquals("https://cdn.example.com/1080p/index.m3u8", variants[0].url)
        assertEquals("1920x1080", variants[0].resolution)
        assertEquals("https://example.com/video/720p/index.m3u8", variants[1].url)
        assertEquals("https://example.com/video/low/index.m3u8", variants[2].url)
    }

    @Test
    fun `parses media playlist with AES-128 key, init map, and relative segments`() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:100
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="keys/key.bin",IV=0x00000000000000000000000000000001
            #EXTINF:6.0,
            seg1.m4s
            #EXTINF:5.5,
            seg2.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        val parsed = HlsPlaylistParser.parseMediaPlaylist("https://cdn.test.org/hls/1080p/index.m3u8", media)
        assertEquals(6, parsed.targetDurationSec)
        assertEquals(100L, parsed.mediaSequence)
        assertEquals("https://cdn.test.org/hls/1080p/init.mp4", parsed.initSegmentUrl)
        assertTrue(parsed.isEndList)
        assertEquals(2, parsed.segments.size)
        assertEquals("https://cdn.test.org/hls/1080p/seg1.m4s", parsed.segments[0].url)
        assertEquals(100L, parsed.segments[0].sequenceNumber)
        assertEquals("AES-128", parsed.segments[0].key?.method)
        assertEquals("https://cdn.test.org/hls/1080p/keys/key.bin", parsed.segments[0].key?.uri)
        assertEquals(101L, parsed.segments[1].sequenceNumber)
    }
}
