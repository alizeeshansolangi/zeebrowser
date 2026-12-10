package com.zeebrowser.app.download

import org.junit.Assert.assertEquals
import org.junit.Test

class ParallelHttpDownloaderTest {

    @Test
    fun `computeSegments splits multi-gigabyte file without overflow`() {
        val fiveGb = 5L * 1024L * 1024L * 1024L + 123L
        val segs = ParallelHttpDownloader.computeSegments(fiveGb, 8)
        assertEquals(8, segs.size)
        assertEquals(0L, segs.first().startByte)
        assertEquals(fiveGb - 1L, segs.last().endByte)
        assertEquals(fiveGb, segs.sumOf { it.totalBytes })
        for (i in 1 until segs.size) {
            assertEquals(segs[i - 1].endByte + 1L, segs[i].startByte)
        }
    }

    @Test
    fun `computeSegments clamps small files to single thread`() {
        val small = 100L * 1024L
        val segs = ParallelHttpDownloader.computeSegments(small, 16)
        assertEquals(1, segs.size)
        assertEquals(0L, segs[0].startByte)
        assertEquals(small - 1L, segs[0].endByte)
    }

    @Test
    fun `extractFileName prefers content-disposition then url then mime`() {
        assertEquals(
            "movie_2026.mp4",
            ParallelHttpDownloader.extractFileName(
                "https://dl.example.com/get?id=99",
                "attachment; filename=\"movie_2026.mp4\"",
                "video/mp4"
            )
        )
        assertEquals(
            "archive.zip",
            ParallelHttpDownloader.extractFileName("https://dl.example.com/files/archive.zip?token=1")
        )
    }
}
