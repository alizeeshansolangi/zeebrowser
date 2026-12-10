package com.zeebrowser.app.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class HlsProgressUpdate(
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val doneSegments: Int,
    val totalSegments: Int,
    val isMerging: Boolean
)

class HlsStreamDownloader(
    private val client: OkHttpClient = ParallelHttpDownloader.defaultHttpClient()
) {

    suspend fun probeVariants(url: String, headers: Map<String, String>): List<HlsVariant> =
        withContext(Dispatchers.IO) {
            val content = fetchText(url, headers)
            if (HlsPlaylistParser.isMasterPlaylist(content)) {
                HlsPlaylistParser.parseMasterPlaylist(url, content)
            } else {
                listOf(HlsVariant(url = url, bandwidth = 0L, resolution = null, label = "Default Stream"))
            }
        }

    suspend fun downloadHls(
        playlistUrl: String,
        headers: Map<String, String>,
        workDir: File,
        outputTempFile: File,
        threadCount: Int,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean,
        onProgress: (HlsProgressUpdate) -> Unit
    ): Pair<Long, Boolean> = withContext(Dispatchers.IO) {
        workDir.mkdirs()
        outputTempFile.parentFile?.mkdirs()

        var mediaUrl = playlistUrl
        var content = fetchText(mediaUrl, headers)
        if (HlsPlaylistParser.isMasterPlaylist(content)) {
            val variants = HlsPlaylistParser.parseMasterPlaylist(mediaUrl, content)
            val best = variants.firstOrNull()
                ?: throw IOException("HLS master playlist contains no playable variants")
            mediaUrl = best.url
            content = fetchText(mediaUrl, headers)
        }

        val playlist = HlsPlaylistParser.parseMediaPlaylist(mediaUrl, content)
        if (playlist.segments.isEmpty()) {
            throw IOException("HLS playlist has zero segments")
        }

        val totalSegs = playlist.segments.size
        val doneSegs = AtomicInteger(0)
        val totalBytes = AtomicLong(0L)
        val lastReportTime = AtomicLong(System.currentTimeMillis())
        val lastReportBytes = AtomicLong(0L)
        val speedSmooth = AtomicLong(0L)

        // Download optional init segment (#EXT-X-MAP for fMP4)
        val initFile = File(workDir, "init.mp4")
        val hasInitSegment = !playlist.initSegmentUrl.isNullOrBlank()
        if (hasInitSegment && !initFile.exists()) {
            val bytes = fetchBytes(playlist.initSegmentUrl!!, headers)
            initFile.writeBytes(bytes)
        }

        // Cache AES-128 keys
        val keyCache = ConcurrentHashMap<String, ByteArray>()
        val sem = Semaphore(threadCount.coerceIn(1, 16))

        coroutineScope {
            val jobs = playlist.segments.map { seg ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        if (cancelSignal.get() || pauseSignal.get()) return@withPermit
                        val segFile = File(workDir, "seg_${seg.index.toString().padStart(6, '0')}.bin")
                        if (segFile.exists() && segFile.length() > 0L) {
                            totalBytes.addAndGet(segFile.length())
                            doneSegs.incrementAndGet()
                            return@withPermit
                        }

                        var data = fetchBytes(seg.url, headers)
                        val keyInfo = seg.key
                        if (keyInfo != null && keyInfo.method == "AES-128" && !keyInfo.uri.isNullOrBlank()) {
                            val keyBytes = keyCache[keyInfo.uri] ?: fetchBytes(keyInfo.uri, headers).also {
                                keyCache[keyInfo.uri] = it
                            }
                            val iv = parseIv(keyInfo.ivHex, seg.sequenceNumber)
                            data = decryptAes128(data, keyBytes, iv)
                        }

                        val tmp = File(workDir, "seg_${seg.index}.tmp")
                        tmp.writeBytes(data)
                        if (!tmp.renameTo(segFile)) {
                            tmp.copyTo(segFile, overwrite = true)
                            tmp.delete()
                        }

                        val currentBytes = totalBytes.addAndGet(segFile.length())
                        val completed = doneSegs.incrementAndGet()

                        val now = System.currentTimeMillis()
                        val prevTime = lastReportTime.get()
                        val elapsed = now - prevTime
                        if (elapsed >= 350L && lastReportTime.compareAndSet(prevTime, now)) {
                            val prevB = lastReportBytes.getAndSet(currentBytes)
                            val inst = ((currentBytes - prevB).coerceAtLeast(0L) * 1000L) / elapsed.coerceAtLeast(1L)
                            val prevS = speedSmooth.get()
                            val smooth = if (prevS == 0L) inst else (prevS * 6 + inst * 4) / 10
                            speedSmooth.set(smooth)
                            onProgress(
                                HlsProgressUpdate(
                                    downloadedBytes = currentBytes,
                                    speedBytesPerSec = smooth,
                                    doneSegments = completed,
                                    totalSegments = totalSegs,
                                    isMerging = false
                                )
                            )
                        }
                    }
                }
            }
            jobs.awaitAll()
        }

        if (cancelSignal.get()) throw CancellationException("Canceled")
        if (pauseSignal.get()) throw ParallelHttpDownloader.PausedException()

        onProgress(
            HlsProgressUpdate(
                downloadedBytes = totalBytes.get(),
                speedBytesPerSec = 0L,
                doneSegments = totalSegs,
                totalSegments = totalSegs,
                isMerging = true
            )
        )

        val buf = ByteArray(64 * 1024)
        var mergedBytes = 0L
        FileOutputStream(outputTempFile).use { out ->
            if (hasInitSegment && initFile.exists()) {
                FileInputStream(initFile).use { input ->
                    while (true) {
                        val r = input.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                        mergedBytes += r
                    }
                }
            }
            for (seg in playlist.segments) {
                val segFile = File(workDir, "seg_${seg.index.toString().padStart(6, '0')}.bin")
                if (!segFile.exists()) throw IOException("Missing HLS segment ${seg.index}")
                FileInputStream(segFile).use { input ->
                    while (true) {
                        val r = input.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                        mergedBytes += r
                    }
                }
            }
        }

        workDir.deleteRecursively()
        mergedBytes to hasInitSegment
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        val req = buildReq(url, headers).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} fetching playlist")
            return resp.body?.string() ?: throw IOException("Empty playlist response")
        }
    }

    private fun fetchBytes(url: String, headers: Map<String, String>): ByteArray {
        val req = buildReq(url, headers).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} fetching segment")
            return resp.body?.bytes() ?: throw IOException("Empty segment response")
        }
    }

    private fun buildReq(url: String, headers: Map<String, String>): Request.Builder {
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

    private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private fun parseIv(ivHex: String?, sequenceNumber: Long): ByteArray {
        if (!ivHex.isNullOrBlank()) {
            val clean = ivHex.removePrefix("0x").removePrefix("0X").padStart(32, '0')
            val out = ByteArray(16)
            for (i in 0 until 16) {
                out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }
        return ByteBuffer.allocate(16).putLong(0L).putLong(sequenceNumber).array()
    }
}
