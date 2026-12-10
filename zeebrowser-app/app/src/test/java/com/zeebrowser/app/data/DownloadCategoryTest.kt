package com.zeebrowser.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadCategoryTest {

    @Test
    fun `classifies videos, music, apps, and documents accurately`() {
        assertEquals(DownloadCategory.VIDEOS, DownloadCategory.classify("clip.mp4", MediaType.VIDEO_DIRECT))
        assertEquals(DownloadCategory.VIDEOS, DownloadCategory.classify("stream.ts", MediaType.VIDEO_HLS))
        assertEquals(DownloadCategory.MUSIC, DownloadCategory.classify("song.m4a", MediaType.AUDIO))
        assertEquals(DownloadCategory.APPS, DownloadCategory.classify("ZeeBrowser.apk", MediaType.FILE))
        assertEquals(DownloadCategory.DOCUMENTS, DownloadCategory.classify("report.pdf", MediaType.FILE))
    }
}
