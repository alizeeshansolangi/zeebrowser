package com.zeebrowser.app.browser

import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.MediaVariantOption
import com.zeebrowser.app.download.ParallelHttpDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object YouTubeStreamExtractor {

    private const val CACHE_TTL_MS = 15L * 60L * 1000L

    @Volatile
    private var initialized = false
    private val initLock = Any()
    private val cache = ConcurrentHashMap<String, Pair<Long, List<DetectedMedia>>>()

    private class OkHttpNewPipeDownloader(
        private val client: OkHttpClient
    ) : Downloader() {

        @Throws(IOException::class, ReCaptchaException::class)
        override fun execute(request: Request): Response {
            val url = request.url()
            val method = request.httpMethod()
            val headers = request.headers()
            val rawBody = request.dataToSend()

            val body: RequestBody? = when {
                rawBody != null -> {
                    val mime = headers["Content-Type"]?.firstOrNull() ?: "application/json"
                    rawBody.toRequestBody(mime.toMediaType())
                }
                method.equals("POST", true) || method.equals("PUT", true) || method.equals("PATCH", true) -> {
                    ByteArray(0).toRequestBody("application/octet-stream".toMediaType())
                }
                else -> null
            }

            val reqBuilder = okhttp3.Request.Builder()
                .url(url)
                .method(method, body)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"
                )

            for ((k, values) in headers) {
                if (k.equals("Accept-Encoding", true) || k.equals("Content-Length", true)) continue
                reqBuilder.removeHeader(k)
                for (v in values) reqBuilder.addHeader(k, v)
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", url)
                }
                val respBody = resp.body?.string().orEmpty()
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    respBody,
                    resp.request.url.toString()
                )
            }
        }
    }

    private fun ensureInit() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                NewPipe.init(OkHttpNewPipeDownloader(ParallelHttpDownloader.defaultHttpClient()))
                initialized = true
            }
        }
    }

    fun isYouTubeVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return extractVideoId(url) != null
    }

    fun extractVideoId(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val path = uri.path.orEmpty()
        if (host == "youtu.be") {
            return path.trim('/').substringBefore('/').takeIf { it.length >= 6 }
        }
        if (host == "youtube.com" || host == "youtube-nocookie.com") {
            if (path.startsWith("/watch")) {
                val query = uri.rawQuery.orEmpty()
                for (param in query.split('&')) {
                    if (param.startsWith("v=")) {
                        return param.substringAfter("v=").substringBefore('&').takeIf { it.length >= 6 }
                    }
                }
            }
            if (path.startsWith("/shorts/") || path.startsWith("/embed/") || path.startsWith("/live/")) {
                return path.trim('/').substringAfter('/').substringBefore('/').takeIf { it.length >= 6 }
            }
        }
        return null
    }

    suspend fun extract(url: String): List<DetectedMedia> = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(url) ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        cache[videoId]?.let { (ts, list) ->
            if (now - ts < CACHE_TTL_MS && list.isNotEmpty()) {
                return@withContext list
            }
        }

        runCatching {
            ensureInit()
            val canonical = "https://www.youtube.com/watch?v=$videoId"
            val info = StreamInfo.getInfo(ServiceList.YouTube, canonical)
            val title = info.name?.takeIf { it.isNotBlank() } ?: "YouTube Video"
            val thumb = info.thumbnails
                .maxByOrNull { it.width * it.height }
                ?.url
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            val duration = info.duration.toDouble()

            val videoVariants = mutableListOf<MediaVariantOption>()
            @Suppress("DEPRECATION")
            val muxed = info.videoStreams
                .filter { !it.content.isNullOrBlank() }
                .sortedByDescending { it.resolution?.removeSuffix("p")?.toIntOrNull() ?: 0 }
            for (s in muxed) {
                @Suppress("DEPRECATION")
                val label = s.resolution?.ifBlank { "MP4" } ?: "MP4"
                if (videoVariants.none { it.label == label }) {
                    videoVariants += MediaVariantOption(url = s.content, label = "$label MP4")
                }
            }

            val hls = info.hlsUrl
            if (!hls.isNullOrBlank()) {
                videoVariants += MediaVariantOption(url = hls, label = "HLS Auto")
            }

            val out = mutableListOf<DetectedMedia>()
            if (videoVariants.isNotEmpty()) {
                val primary = videoVariants.first()
                out += DetectedMedia(
                    url = primary.url,
                    pageUrl = url,
                    title = title,
                    mimeType = if (primary.label == "HLS Auto") "application/vnd.apple.mpegurl" else "video/mp4",
                    mediaType = if (primary.label == "HLS Auto") MediaType.VIDEO_HLS else MediaType.VIDEO_DIRECT,
                    referer = "https://www.youtube.com/",
                    origin = "https://www.youtube.com",
                    thumbnailUrl = thumb,
                    durationSec = duration,
                    resolution = primary.label,
                    groupKey = "yt:video:$videoId",
                    variants = videoVariants,
                    isPlaying = true,
                    isVisible = true,
                    detectedAt = now
                )
            }

            val bestAudio = info.audioStreams
                .filter { !it.content.isNullOrBlank() }
                .maxByOrNull { it.averageBitrate }
            if (bestAudio != null) {
                out += DetectedMedia(
                    url = bestAudio.content,
                    pageUrl = url,
                    title = "$title (Audio)",
                    mimeType = "audio/mp4",
                    mediaType = MediaType.AUDIO,
                    referer = "https://www.youtube.com/",
                    origin = "https://www.youtube.com",
                    thumbnailUrl = thumb,
                    durationSec = duration,
                    resolution = "${bestAudio.averageBitrate}kbps M4A",
                    groupKey = "yt:audio:$videoId",
                    variants = listOf(
                        MediaVariantOption(
                            url = bestAudio.content,
                            label = "${bestAudio.averageBitrate}kbps M4A"
                        )
                    ),
                    isPlaying = false,
                    isVisible = true,
                    detectedAt = now - 1L
                )
            }

            if (out.isNotEmpty()) {
                cache[videoId] = now to out
            }
            out
        }.getOrDefault(emptyList())
    }
}
