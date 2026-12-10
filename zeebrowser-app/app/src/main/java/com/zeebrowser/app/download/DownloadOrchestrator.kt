package com.zeebrowser.app.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.BrowserDatabase
import com.zeebrowser.app.data.BrowserPrefs
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.data.DownloadItem
import com.zeebrowser.app.data.DownloadStatus
import com.zeebrowser.app.data.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class DownloadOrchestrator(
    private val context: Context,
    private val database: BrowserDatabase,
    private val prefs: BrowserPrefs
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dohClient = ParallelHttpDownloader.defaultHttpClient(DoHDns { prefs.dnsProvider })
    private val httpDownloader = ParallelHttpDownloader(dohClient)
    private val hlsDownloader = HlsStreamDownloader(dohClient)

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    val activeCount: StateFlow<Int> = _downloads
        .map { list -> list.count { it.status.isActive } }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pauseSignals = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelSignals = ConcurrentHashMap<String, AtomicBoolean>()
    private val tempDir = File(context.filesDir, "dl_tmp").apply { mkdirs() }

    init {
        database.markActiveAsPausedOnStartup()
        _downloads.value = database.getAllDownloads()
    }

    suspend fun probeHlsVariants(url: String, headers: Map<String, String>): List<HlsVariant> {
        return runCatching { hlsDownloader.probeVariants(url, headers) }.getOrDefault(emptyList())
    }

    fun enqueueDownload(
        url: String,
        fileName: String,
        mediaType: MediaType,
        threadCount: Int,
        cookies: String? = null,
        referer: String? = null,
        userAgent: String? = null,
        origin: String? = null,
        isPrivate: Boolean = false,
        saveToVault: Boolean = false
    ): String {
        val id = UUID.randomUUID().toString()
        val safeName = UrlUtils.sanitizeFileName(
            fileName.ifBlank { ParallelHttpDownloader.extractFileName(url) }
        )
        val headersJson = ParallelHttpDownloader.encodeHeadersJson(cookies, referer, userAgent, origin)
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = safeName,
            mediaType = mediaType,
            threadCount = threadCount.coerceIn(1, 16),
            status = DownloadStatus.QUEUED,
            headersJson = headersJson,
            isPrivate = isPrivate || saveToVault,
            isVaultFile = saveToVault
        )
        upsertState(item)
        if (prefs.wifiOnlyDownloads && !isWifiConnected()) {
            upsertState(
                item.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = "Waiting for Wi-Fi"
                )
            )
            return id
        }
        startDownloadJob(item)
        return id
    }

    fun toggleDownloadPrivate(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        upsertState(item.copy(isPrivate = !item.isPrivate))
    }

    fun moveToSecureVault(id: String): Boolean {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return false
        if (item.isVaultFile || item.status != DownloadStatus.COMPLETED || item.savePath.isBlank()) {
            return false
        }
        return runCatching {
            val tmpCopy = File(tempDir, "${id}_vault_move.tmp")
            if (item.savePath.startsWith("content://")) {
                val uri = Uri.parse(item.savePath)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmpCopy.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                } ?: return false
                runCatching { context.contentResolver.delete(uri, null, null) }
            } else {
                val src = File(item.savePath)
                if (!src.exists()) return false
                src.inputStream().use { input ->
                    tmpCopy.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                }
                src.delete()
            }
            val vaultPath = ParallelHttpDownloader.saveToPrivateVault(context, tmpCopy, item.fileName)
            upsertState(item.copy(savePath = vaultPath, isPrivate = true, isVaultFile = true))
            true
        }.getOrDefault(false)
    }

    fun zeroTraceDelete(id: String): Boolean {
        cancelSignals[id]?.set(true)
        activeJobs[id]?.cancel()
        val item = _downloads.value.firstOrNull { it.id == id }
        cleanupTempFiles(id)
        var deletedFromStorage = true

        if (item != null && item.savePath.isNotBlank()) {
            deletedFromStorage = false
            runCatching {
                if (item.savePath.startsWith("content://")) {
                    val uri = Uri.parse(item.savePath)
                    var rows = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
                    if (rows <= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.fileName.isNotBlank()) {
                        rows = runCatching {
                            context.contentResolver.delete(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                                arrayOf(item.fileName, "%ZeeBrowser%")
                            )
                        }.getOrDefault(0)
                    }
                    @Suppress("DEPRECATION")
                    val physicalFallback = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "ZeeBrowser/${item.fileName}"
                    )
                    if (physicalFallback.exists()) {
                        physicalFallback.delete()
                    }
                    val stillReadable = runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
                    }.getOrDefault(false)
                    deletedFromStorage = (rows > 0 || !stillReadable) && !physicalFallback.exists()
                } else {
                    val f = File(item.savePath)
                    if (f.exists()) {
                        // Overwrite header bytes before unlinking vault file
                        if (item.isVaultFile && f.length() > 0L) {
                            RandomAccessFile(f, "rw").use { raf ->
                                val wipeLen = minOf(f.length(), 65536L).toInt()
                                raf.seek(0L)
                                raf.write(ByteArray(wipeLen))
                            }
                        }
                        f.delete()
                    }
                    if (!item.isVaultFile) {
                        @Suppress("DEPRECATION")
                        runCatching {
                            context.contentResolver.delete(
                                MediaStore.Files.getContentUri("external"),
                                "${MediaStore.MediaColumns.DATA} = ?",
                                arrayOf(f.absolutePath)
                            )
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.fileName.isNotBlank()) {
                            runCatching {
                                context.contentResolver.delete(
                                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                    "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                                    arrayOf(item.fileName, "%ZeeBrowser%")
                                )
                            }
                        }
                    }
                    deletedFromStorage = !f.exists()
                }
            }
        }

        DiagnosticLogger.log(
            if (deletedFromStorage) DiagnosticLogger.Severity.INFO else DiagnosticLogger.Severity.WARN,
            "DOWNLOADS_VAULT",
            "Permanent delete executed",
            mapOf(
                "fileName" to (item?.fileName ?: id),
                "isVaultFile" to (item?.isVaultFile ?: false),
                "savePath" to (item?.savePath ?: ""),
                "deletedFromStorage" to deletedFromStorage
            )
        )
        database.deleteDownload(id)
        _downloads.value = _downloads.value.filterNot { it.id == id }
        syncForegroundService()
        return deletedFromStorage
    }

    fun pauseDownload(id: String) {
        pauseSignals[id]?.set(true)
    }

    fun resumeDownload(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        if (item.status.isActive) return
        if (prefs.wifiOnlyDownloads && !isWifiConnected()) {
            upsertState(item.copy(status = DownloadStatus.PAUSED, errorMessage = "Waiting for Wi-Fi"))
            return
        }
        val reset = item.copy(status = DownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
        upsertState(reset)
        startDownloadJob(reset)
    }

    fun cancelDownload(id: String) {
        cancelSignals[id]?.set(true)
        activeJobs[id]?.cancel()
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        cleanupTempFiles(id)
        upsertState(item.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, etaSeconds = -1L))
        syncForegroundService()
    }

    fun deleteDownload(id: String) {
        zeroTraceDelete(id)
    }

    fun wipeAllDownloadsZeroTrace() {
        val snapshotIds = _downloads.value.map { it.id }
        snapshotIds.forEach { zeroTraceDelete(it) }
        val vaultDir = File(context.filesDir, "private_vault")
        if (vaultDir.exists()) {
            vaultDir.walkBottomUp().forEach { f ->
                if (f.isFile && f.length() > 0L && f.name != ".nomedia") {
                    runCatching {
                        RandomAccessFile(f, "rw").use { raf ->
                            val wipeLen = minOf(f.length(), 65536L).toInt()
                            raf.seek(0L)
                            raf.write(ByteArray(wipeLen))
                        }
                    }
                }
                if (f != vaultDir) {
                    runCatching { f.delete() }
                }
            }
        }
        tempDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        _downloads.value = emptyList()
        syncForegroundService()
    }

    private fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun startDownloadJob(initialItem: DownloadItem) {
        val id = initialItem.id
        val pauseSignal = AtomicBoolean(false)
        val cancelSignal = AtomicBoolean(false)
        pauseSignals[id] = pauseSignal
        cancelSignals[id] = cancelSignal

        DownloadForegroundService.start(context)

        val job = scope.launch {
            try {
                val headers = ParallelHttpDownloader.parseHeadersJson(initialItem.headersJson)
                val retryDelays = longArrayOf(2000L, 5000L, 10000L)
                var attempt = 0

                while (true) {
                    try {
                        if (prefs.wifiOnlyDownloads && !isWifiConnected()) {
                            val latest = _downloads.value.firstOrNull { it.id == id } ?: initialItem
                            upsertState(
                                latest.copy(
                                    status = DownloadStatus.PAUSED,
                                    speedBytesPerSec = 0L,
                                    errorMessage = "Waiting for Wi-Fi"
                                )
                            )
                            return@launch
                        }
                        runSingleAttempt(id, initialItem, headers, pauseSignal, cancelSignal)
                        break
                    } catch (io: IOException) {
                        if (cancelSignal.get() || pauseSignal.get()) throw io
                        if (attempt >= retryDelays.size) throw io
                        val waitMs = retryDelays[attempt++]
                        val latest = _downloads.value.firstOrNull { it.id == id } ?: initialItem
                        upsertState(
                            latest.copy(
                                errorMessage = "Reconnecting (retry $attempt/3)...",
                                speedBytesPerSec = 0L
                            )
                        )
                        delay(waitMs)
                    }
                }
            } catch (_: ParallelHttpDownloader.PausedException) {
                val latest = _downloads.value.firstOrNull { it.id == id } ?: initialItem
                upsertState(latest.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L))
            } catch (_: CancellationException) {
                if (!cancelSignal.get()) {
                    val latest = _downloads.value.firstOrNull { it.id == id } ?: initialItem
                    upsertState(latest.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L))
                }
            } catch (t: Throwable) {
                val latest = _downloads.value.firstOrNull { it.id == id } ?: initialItem
                upsertState(
                    latest.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        errorMessage = t.message ?: "Download failed"
                    )
                )
            } finally {
                activeJobs.remove(id)
                pauseSignals.remove(id)
                cancelSignals.remove(id)
                syncForegroundService()
            }
        }
        activeJobs[id] = job
    }

    private suspend fun runSingleAttempt(
        id: String,
        initialItem: DownloadItem,
        headers: Map<String, String>,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean
    ) {
        var current = (_downloads.value.firstOrNull { it.id == id } ?: initialItem)
            .copy(status = DownloadStatus.PROBING, errorMessage = null)
        upsertState(current)

        if (current.mediaType == MediaType.VIDEO_HLS ||
            current.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        ) {
            val hlsWorkDir = File(tempDir, "${id}_hls")
            val outTmp = File(tempDir, "$id.part")
            current = current.copy(status = DownloadStatus.DOWNLOADING)
            upsertState(current)

            val (mergedSize, isFmp4) = hlsDownloader.downloadHls(
                playlistUrl = current.url,
                headers = headers,
                workDir = hlsWorkDir,
                outputTempFile = outTmp,
                threadCount = current.threadCount,
                pauseSignal = pauseSignal,
                cancelSignal = cancelSignal
            ) { update ->
                val latest = _downloads.value.firstOrNull { it.id == id } ?: current
                val updated = latest.copy(
                    status = if (update.isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING,
                    downloadedBytes = update.downloadedBytes,
                    speedBytesPerSec = update.speedBytesPerSec,
                    hlsDoneSegments = update.doneSegments,
                    hlsTotalSegments = update.totalSegments,
                    errorMessage = null
                )
                upsertState(updated)
            }

            val desiredExt = if (isFmp4) "mp4" else "ts"
            val base = current.fileName.substringBeforeLast('.', current.fileName)
            val finalName = UrlUtils.sanitizeFileName("$base.$desiredExt")
            val exportedPath = if (current.isVaultFile) {
                ParallelHttpDownloader.saveToPrivateVault(context, outTmp, finalName)
            } else {
                ParallelHttpDownloader.exportToPublicDownloads(
                    context = context,
                    sourceFile = outTmp,
                    desiredFileName = finalName,
                    mimeType = if (isFmp4) "video/mp4" else "video/mp2t"
                )
            }

            val completed = (_downloads.value.firstOrNull { it.id == id } ?: current).copy(
                fileName = finalName,
                savePath = exportedPath,
                totalBytes = mergedSize,
                downloadedBytes = mergedSize,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                status = DownloadStatus.COMPLETED,
                errorMessage = null
            )
            upsertState(completed)
        } else {
            val probe = httpDownloader.probe(current.url, headers)
            val resolvedName = if (current.fileName.isBlank() || current.fileName.startsWith("download_")) {
                probe.suggestedFileName
            } else {
                current.fileName
            }
            val partFile = File(tempDir, "$id.part")
            current = current.copy(
                url = probe.finalUrl,
                fileName = resolvedName,
                totalBytes = probe.contentLength,
                status = DownloadStatus.DOWNLOADING,
                errorMessage = null
            )
            upsertState(current)

            val totalDownloaded = httpDownloader.downloadToFile(
                url = probe.finalUrl,
                headers = headers,
                partFile = partFile,
                totalBytes = probe.contentLength,
                supportsRanges = probe.supportsRanges,
                requestedThreads = current.threadCount,
                existingSegments = current.segments,
                pauseSignal = pauseSignal,
                cancelSignal = cancelSignal,
                onSegmentsInitialized = { segs ->
                    val latest = _downloads.value.firstOrNull { it.id == id } ?: current
                    upsertState(latest.copy(segments = segs))
                },
                onProgress = { prog ->
                    val latest = _downloads.value.firstOrNull { it.id == id } ?: current
                    upsertState(
                        latest.copy(
                            downloadedBytes = prog.downloadedBytes,
                            totalBytes = if (prog.totalBytes > 0L) prog.totalBytes else latest.totalBytes,
                            speedBytesPerSec = prog.speedBytesPerSec,
                            etaSeconds = prog.etaSeconds,
                            segments = prog.segments,
                            errorMessage = null
                        )
                    )
                }
            )

            val exportedPath = if (current.isVaultFile) {
                ParallelHttpDownloader.saveToPrivateVault(context, partFile, resolvedName)
            } else {
                ParallelHttpDownloader.exportToPublicDownloads(
                    context = context,
                    sourceFile = partFile,
                    desiredFileName = resolvedName,
                    mimeType = probe.contentType
                )
            }

            val completed = (_downloads.value.firstOrNull { it.id == id } ?: current).copy(
                savePath = exportedPath,
                totalBytes = if (current.totalBytes > 0L) current.totalBytes else totalDownloaded,
                downloadedBytes = totalDownloaded,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                status = DownloadStatus.COMPLETED,
                errorMessage = null
            )
            upsertState(completed)
        }
    }

    private fun upsertState(item: DownloadItem) {
        database.upsertDownload(item)
        val current = _downloads.value.toMutableList()
        val idx = current.indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            current[idx] = item
        } else {
            current.add(0, item)
        }
        _downloads.value = current
    }

    private fun cleanupTempFiles(id: String) {
        File(tempDir, "$id.part").delete()
        File(tempDir, "${id}_hls").deleteRecursively()
    }

    private fun syncForegroundService() {
        val remaining = _downloads.value.count { it.status.isActive }
        if (remaining == 0) {
            DownloadForegroundService.stop(context)
        }
    }
}
