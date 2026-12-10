package com.zeebrowser.app.browser

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object VideoThumbnailCache {

    private val cache = LruCache<String, Bitmap>(24)

    fun getCached(url: String): Bitmap? = cache.get(url)?.takeIf { !it.isRecycled }

    suspend fun loadFrame(
        url: String,
        referer: String?,
        userAgent: String?
    ): Bitmap? = withContext(Dispatchers.IO) {
        getCached(url)?.let { return@withContext it }
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext null
        }
        val cleanPath = url.substringBefore('?').lowercase()
        if (cleanPath.endsWith(".m3u8") || cleanPath.endsWith(".mpd") ||
            cleanPath.endsWith(".zip") || cleanPath.endsWith(".apk") || cleanPath.endsWith(".pdf")
        ) {
            return@withContext null
        }

        val retriever = MediaMetadataRetriever()
        try {
            val headers = hashMapOf<String, String>()
            if (!referer.isNullOrBlank()) headers["Referer"] = referer
            if (!userAgent.isNullOrBlank()) headers["User-Agent"] = userAgent
            retriever.setDataSource(url, headers)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: return@withContext null
            val scaled = Bitmap.createScaledBitmap(raw, 240, 140, true)
            if (scaled !== raw && !raw.isRecycled) raw.recycle()
            cache.put(url, scaled)
            scaled
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
