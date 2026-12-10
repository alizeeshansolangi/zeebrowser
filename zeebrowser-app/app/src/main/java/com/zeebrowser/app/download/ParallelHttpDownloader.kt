package com.zeebrowser.app.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.SegmentProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class ProbeResult(
    val finalUrl: String,
    val contentLength: Long,
    val supportsRanges: Boolean,
    val contentType: String?,
    val suggestedFileName: String
)

data class HttpProgressUpdate(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val segments: List<SegmentProgress>
)

class ParallelHttpDownloader(
    private val client: OkHttpClient = defaultHttpClient()
) {

    suspend fun probe(url: String, headers: Map<String, String>): ProbeResult = withContext(Dispatchers.IO) {
        val headReq = buildRequest(url, headers).head().build()
        runCatching {
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.lowercase(Locale.ROOT)
                    val supportsRanges = acceptRanges == "bytes" && len > 0L
                    val cd = resp.header("Content-Disposition")
                    val ct = resp.header("Content-Type")
                    val finalUrl = resp.request.url.toString()
                    return@withContext ProbeResult(
                        finalUrl = finalUrl,
                        contentLength = len,
                        supportsRanges = supportsRanges,
                        contentType = ct,
                        suggestedFileName = extractFileName(finalUrl, cd, ct)
                    )
                }
            }
        }

        // Fallback: GET with Range: bytes=0-0
        val rangeReq = buildRequest(url, headers)
            .addHeader("Range", "bytes=0-0")
            .get()
            .build()
        client.newCall(rangeReq).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val cd = resp.header("Content-Disposition")
            val ct = resp.header("Content-Type")
            val contentRange = resp.header("Content-Range")
            var totalLen = -1L
            var supportsRanges = false
            if (resp.code == 206 && contentRange != null) {
                supportsRanges = true
                totalLen = contentRange.substringAfter('/', "").trim().toLongOrNull() ?: -1L
            } else if (resp.isSuccessful) {
                totalLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                supportsRanges = resp.header("Accept-Ranges")?.equals("bytes", true) == true && totalLen > 0L
            }
            ProbeResult(
                finalUrl = finalUrl,
                contentLength = totalLen,
                supportsRanges = supportsRanges,
                contentType = ct,
                suggestedFileName = extractFileName(finalUrl, cd, ct)
            )
        }
    }

    suspend fun downloadToFile(
        url: String,
        headers: Map<String, String>,
        partFile: File,
        totalBytes: Long,
        supportsRanges: Boolean,
        requestedThreads: Int,
        existingSegments: List<SegmentProgress>,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean,
        onSegmentsInitialized: (List<SegmentProgress>) -> Unit,
        onProgress: (HttpProgressUpdate) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        partFile.parentFile?.mkdirs()

        val useSegmented = supportsRanges && totalBytes >= MIN_SEGMENTED_BYTES && requestedThreads > 1
        if (!useSegmented) {
            return@withContext downloadSingleStream(
                url = url,
                headers = headers,
                partFile = partFile,
                knownTotal = totalBytes,
                supportsRanges = supportsRanges,
                pauseSignal = pauseSignal,
                cancelSignal = cancelSignal,
                onProgress = onProgress
            )
        }

        val segments = if (existingSegments.isNotEmpty() &&
            existingSegments.sumOf { it.totalBytes } == totalBytes
        ) {
            existingSegments.map { it.copy() }
        } else {
            computeSegments(totalBytes, requestedThreads)
        }
        onSegmentsInitialized(segments)

        RandomAccessFile(partFile, "rw").use { raf ->
            if (raf.length() != totalBytes) {
                raf.setLength(totalBytes)
            }
        }

        val mutableSegments = segments.toMutableList()
        val totalDownloaded = AtomicLong(segments.sumOf { it.downloadedBytes })
        val lastReportTime = AtomicLong(System.currentTimeMillis())
        val lastReportBytes = AtomicLong(totalDownloaded.get())
        val speedSmooth = AtomicLong(0L)

        coroutineScope {
            val jobs = mutableSegments.indices.map { idx ->
                async(Dispatchers.IO) {
                    downloadSegment(
                        url = url,
                        headers = headers,
                        partFile = partFile,
                        segments = mutableSegments,
                        segIndex = idx,
                        totalBytes = totalBytes,
                        totalDownloaded = totalDownloaded,
                        lastReportTime = lastReportTime,
                        lastReportBytes = lastReportBytes,
                        speedSmooth = speedSmooth,
                        pauseSignal = pauseSignal,
                        cancelSignal = cancelSignal,
                        onProgress = onProgress
                    )
                }
            }
            jobs.awaitAll()
        }

        if (cancelSignal.get()) throw CancellationException("Canceled")
        if (pauseSignal.get()) throw PausedException()
        totalDownloaded.get()
    }

    private fun downloadSegment(
        url: String,
        headers: Map<String, String>,
        partFile: File,
        segments: MutableList<SegmentProgress>,
        segIndex: Int,
        totalBytes: Long,
        totalDownloaded: AtomicLong,
        lastReportTime: AtomicLong,
        lastReportBytes: AtomicLong,
        speedSmooth: AtomicLong,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean,
        onProgress: (HttpProgressUpdate) -> Unit
    ) {
        val seg = synchronized(segments) { segments[segIndex] }
        val segSize = seg.totalBytes
        if (seg.downloadedBytes >= segSize) return

        var currentPos = seg.startByte + seg.downloadedBytes
        var doneInSeg = seg.downloadedBytes

        val req = buildRequest(url, headers)
            .addHeader("Range", "bytes=$currentPos-${seg.endByte}")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code != 206 && resp.code != 200) {
                throw IOException("HTTP ${resp.code} on segment $segIndex")
            }
            val body = resp.body ?: throw IOException("Empty response body on segment $segIndex")
            val stream = body.byteStream()
            val buffer = ByteArray(64 * 1024)

            RandomAccessFile(partFile, "rw").use { raf ->
                raf.seek(currentPos)
                while (true) {
                    if (cancelSignal.get() || pauseSignal.get()) return
                    val read = stream.read(buffer)
                    if (read == -1) break
                    val remaining = seg.endByte - currentPos + 1L
                    val toWrite = minOf(read.toLong(), remaining).toInt()
                    if (toWrite <= 0) break

                    raf.write(buffer, 0, toWrite)
                    currentPos += toWrite
                    doneInSeg += toWrite
                    val overall = totalDownloaded.addAndGet(toWrite.toLong())

                    synchronized(segments) {
                        segments[segIndex] = segments[segIndex].copy(downloadedBytes = doneInSeg)
                    }

                    maybeEmitProgress(
                        overall = overall,
                        totalBytes = totalBytes,
                        segments = segments,
                        lastReportTime = lastReportTime,
                        lastReportBytes = lastReportBytes,
                        speedSmooth = speedSmooth,
                        onProgress = onProgress
                    )

                    if (doneInSeg >= segSize) break
                }
            }
        }
    }

    private fun downloadSingleStream(
        url: String,
        headers: Map<String, String>,
        partFile: File,
        knownTotal: Long,
        supportsRanges: Boolean,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean,
        onProgress: (HttpProgressUpdate) -> Unit
    ): Long {
        val existingBytes = if (supportsRanges && partFile.exists()) partFile.length() else 0L
        val reqBuilder = buildRequest(url, headers).get()
        if (existingBytes > 0L) {
            reqBuilder.addHeader("Range", "bytes=$existingBytes-")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                throw IOException("HTTP ${resp.code}")
            }
            val append = resp.code == 206 && existingBytes > 0L
            val offset = if (append) existingBytes else 0L
            val respLen = resp.body?.contentLength() ?: -1L
            val total = when {
                knownTotal > 0L -> knownTotal
                respLen > 0L -> offset + respLen
                else -> -1L
            }
            val body = resp.body ?: throw IOException("Empty response body")
            val stream = body.byteStream()
            val buffer = ByteArray(64 * 1024)
            var downloaded = offset
            val lastReportTime = AtomicLong(System.currentTimeMillis())
            val lastReportBytes = AtomicLong(downloaded)
            val speedSmooth = AtomicLong(0L)

            RandomAccessFile(partFile, "rw").use { raf ->
                if (!append) raf.setLength(0L)
                raf.seek(offset)
                while (true) {
                    if (cancelSignal.get()) throw CancellationException("Canceled")
                    if (pauseSignal.get()) throw PausedException()
                    val read = stream.read(buffer)
                    if (read == -1) break
                    raf.write(buffer, 0, read)
                    downloaded += read

                    maybeEmitProgress(
                        overall = downloaded,
                        totalBytes = total,
                        segments = emptyList(),
                        lastReportTime = lastReportTime,
                        lastReportBytes = lastReportBytes,
                        speedSmooth = speedSmooth,
                        onProgress = onProgress
                    )
                }
            }
            onProgress(
                HttpProgressUpdate(
                    downloadedBytes = downloaded,
                    totalBytes = if (total > 0L) total else downloaded,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    segments = emptyList()
                )
            )
            return downloaded
        }
    }

    private fun maybeEmitProgress(
        overall: Long,
        totalBytes: Long,
        segments: List<SegmentProgress>,
        lastReportTime: AtomicLong,
        lastReportBytes: AtomicLong,
        speedSmooth: AtomicLong,
        onProgress: (HttpProgressUpdate) -> Unit
    ) {
        val now = System.currentTimeMillis()
        val prevTime = lastReportTime.get()
        val elapsed = now - prevTime
        if (elapsed >= 350L && lastReportTime.compareAndSet(prevTime, now)) {
            val prevBytes = lastReportBytes.getAndSet(overall)
            val deltaBytes = (overall - prevBytes).coerceAtLeast(0L)
            val instSpeed = (deltaBytes * 1000L) / elapsed.coerceAtLeast(1L)
            val prevSpeed = speedSmooth.get()
            val smooth = if (prevSpeed == 0L) instSpeed else (prevSpeed * 6 + instSpeed * 4) / 10
            speedSmooth.set(smooth)
            val eta = if (totalBytes > 0L && smooth > 0L) {
                ((totalBytes - overall).coerceAtLeast(0L)) / smooth
            } else {
                -1L
            }
            val snapshot = synchronized(segments) { segments.toList() }
            onProgress(
                HttpProgressUpdate(
                    downloadedBytes = overall,
                    totalBytes = totalBytes,
                    speedBytesPerSec = smooth,
                    etaSeconds = eta,
                    segments = snapshot
                )
            )
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request.Builder {
        val b = Request.Builder().url(url)
        var hasUa = false
        for ((k, v) in headers) {
            if (v.isNotBlank()) {
                b.header(k, v)
                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            }
        }
        if (!hasUa) {
            b.header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
        }
        return b
    }

    class PausedException : Exception("Download paused")

    companion object {
        const val MIN_SEGMENTED_BYTES = 512L * 1024L

        fun defaultHttpClient(dns: okhttp3.Dns = okhttp3.Dns.SYSTEM): OkHttpClient = OkHttpClient.Builder()
            .dns(dns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun computeSegments(totalBytes: Long, requestedThreads: Int): List<SegmentProgress> {
            if (totalBytes <= 0L) return emptyList()
            val threads = if (totalBytes < MIN_SEGMENTED_BYTES) 1 else requestedThreads.coerceIn(1, 16)
            if (threads == 1) {
                return listOf(SegmentProgress(index = 0, startByte = 0L, endByte = totalBytes - 1L))
            }
            val chunkSize = totalBytes / threads.toLong()
            val out = ArrayList<SegmentProgress>(threads)
            var start = 0L
            for (i in 0 until threads) {
                val end = if (i == threads - 1) totalBytes - 1L else (start + chunkSize - 1L)
                out += SegmentProgress(index = i, startByte = start, endByte = end)
                start = end + 1L
            }
            return out
        }

        fun extractFileName(
            url: String,
            contentDisposition: String? = null,
            mimeType: String? = null
        ): String {
            if (!contentDisposition.isNullOrBlank()) {
                val utfMatch = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
                    .find(contentDisposition)?.groupValues?.getOrNull(1)
                if (!utfMatch.isNullOrBlank()) {
                    val decoded = runCatching { URLDecoder.decode(utfMatch, "UTF-8") }.getOrDefault(utfMatch)
                    return UrlUtils.sanitizeFileName(decoded)
                }
                val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
                    .find(contentDisposition)?.groupValues?.getOrNull(1)
                if (!plainMatch.isNullOrBlank()) {
                    return UrlUtils.sanitizeFileName(plainMatch)
                }
            }

            val cleanPath = url.substringBefore('#').substringBefore('?')
            val lastSeg = cleanPath.substringAfterLast('/', "")
            val decodedSeg = runCatching { URLDecoder.decode(lastSeg, "UTF-8") }.getOrDefault(lastSeg)
            if (decodedSeg.isNotBlank() && decodedSeg.contains('.')) {
                return UrlUtils.sanitizeFileName(decodedSeg)
            }

            val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
            val ext = cleanMime?.let {
                MimeTypeMap.getSingleton().getExtensionFromMimeType(it)
                    ?: fallbackExtForMime(it)
            }
            val base = decodedSeg.ifBlank { "download_${System.currentTimeMillis() / 1000}" }
            return UrlUtils.sanitizeFileName(if (ext != null && !base.endsWith(".$ext", true)) "$base.$ext" else base)
        }

        private fun fallbackExtForMime(mime: String): String? = when (mime) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/mp2t" -> "ts"
            "audio/mpeg" -> "mp3"
            "audio/mp4" -> "m4a"
            "application/pdf" -> "pdf"
            "application/zip" -> "zip"
            "application/vnd.android.package-archive" -> "apk"
            else -> null
        }

        fun parseHeadersJson(json: String): Map<String, String> {
            if (json.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(json)
                val map = linkedMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k, "")
                    if (v.isNotBlank()) map[k] = v
                }
                map
            }.getOrDefault(emptyMap())
        }

        fun encodeHeadersJson(
            cookies: String? = null,
            referer: String? = null,
            userAgent: String? = null,
            origin: String? = null
        ): String {
            val obj = JSONObject()
            if (!cookies.isNullOrBlank()) obj.put("Cookie", cookies)
            if (!referer.isNullOrBlank()) obj.put("Referer", referer)
            if (!userAgent.isNullOrBlank()) obj.put("User-Agent", userAgent)
            if (!origin.isNullOrBlank()) obj.put("Origin", origin)
            return obj.toString()
        }

        fun saveToPrivateVault(
            context: Context,
            sourceFile: File,
            desiredFileName: String
        ): String {
            val safeName = UrlUtils.sanitizeFileName(desiredFileName)
            val vaultDir = File(context.filesDir, "private_vault").apply { mkdirs() }
            val noMedia = File(vaultDir, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
            val target = uniqueFile(vaultDir, safeName)
            FileInputStream(sourceFile).use { input ->
                target.outputStream().use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            }
            sourceFile.delete()
            return target.absolutePath
        }

        fun exportToPublicDownloads(
            context: Context,
            sourceFile: File,
            desiredFileName: String,
            mimeType: String?
        ): String {
            val safeName = UrlUtils.sanitizeFileName(desiredFileName)
            val resolvedMime = mimeType?.substringBefore(';')?.trim()
                ?: guessMimeFromName(safeName)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ZeeBrowser")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out, 64 * 1024)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    sourceFile.delete()
                    return uri.toString()
                }
            }

            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "ZeeBrowser"
            )
            dir.mkdirs()
            val target = uniqueFile(dir, safeName)
            FileInputStream(sourceFile).use { input ->
                target.outputStream().use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            }
            sourceFile.delete()
            return target.absolutePath
        }

        private fun uniqueFile(dir: File, fileName: String): File {
            var candidate = File(dir, fileName)
            if (!candidate.exists()) return candidate
            val dot = fileName.lastIndexOf('.')
            val base = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var n = 1
            while (candidate.exists()) {
                candidate = File(dir, "$base ($n)$ext")
                n++
            }
            return candidate
        }

        private fun guessMimeFromName(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when (ext) {
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "ts" -> "video/mp2t"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "pdf" -> "application/pdf"
                "zip" -> "application/zip"
                "apk" -> "application/vnd.android.package-archive"
                else -> "application/octet-stream"
            }
        }
    }
}
