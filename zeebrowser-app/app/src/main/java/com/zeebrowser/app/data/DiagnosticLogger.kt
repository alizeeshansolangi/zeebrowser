package com.zeebrowser.app.data

import android.content.Context
import android.os.Build
import androidx.webkit.WebViewCompat
import com.zeebrowser.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

object DiagnosticLogger {

    enum class Severity {
        INFO,
        WARN,
        ERROR,
        ANOMALY,
        CRASH
    }

    data class LogStats(
        val total: Int = 0,
        val errors: Int = 0,
        val anomalies: Int = 0,
        val crashes: Int = 0
    )

    private const val MAX_EVENTS = 500
    private const val MAX_FILE_BYTES = 512L * 1024L

    private val lock = Any()
    private val ring = ArrayDeque<JSONObject>()
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var logFile: File? = null
    private var appVersionName: String = "3.3.0"
    private var appVersionCode: Int = 10
    private var deviceInfo: Map<String, Any?> = emptyMap()
    @Volatile
    private var crashHandlerInstalled = false

    private val _stats = MutableStateFlow(LogStats())
    val stats: StateFlow<LogStats> = _stats.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val dir = File(appCtx.filesDir, "diagnostics").apply { mkdirs() }
        val targetFile = File(dir, "zee_logs.jsonl")
        val webViewPkg = runCatching { WebViewCompat.getCurrentWebViewPackage(appCtx) }.getOrNull()

        synchronized(lock) {
            logFile = targetFile
            appVersionName = runCatching { BuildConfig.VERSION_NAME }.getOrDefault("3.3.0")
            appVersionCode = runCatching { BuildConfig.VERSION_CODE }.getOrDefault(10)
            deviceInfo = linkedMapOf(
                "manufacturer" to Build.MANUFACTURER,
                "model" to Build.MODEL,
                "androidRelease" to Build.VERSION.RELEASE,
                "sdkInt" to Build.VERSION.SDK_INT,
                "webViewPackage" to (webViewPkg?.packageName ?: "unknown"),
                "webViewVersion" to (webViewPkg?.versionName ?: "unknown")
            )
            ring.clear()
            if (targetFile.exists()) {
                runCatching {
                    targetFile.readLines().takeLast(MAX_EVENTS).forEach { line ->
                        if (line.isNotBlank()) {
                            runCatching { JSONObject(line) }.getOrNull()?.let { ring.addLast(it) }
                        }
                    }
                }
            }
            updateStatsLocked()
        }

        if (!crashHandlerInstalled) {
            crashHandlerInstalled = true
            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    logInternal(
                        severity = Severity.CRASH,
                        category = "UNCAUGHT_CRASH",
                        message = "${throwable.javaClass.name}: ${throwable.message.orEmpty()}",
                        details = mapOf(
                            "thread" to thread.name,
                            "stackTrace" to throwable.stackTraceToString().take(3500)
                        ),
                        syncDiskWrite = true
                    )
                }
                prevHandler?.uncaughtException(thread, throwable)
            }
        }

        log(
            Severity.INFO,
            "APP_START",
            "ZeeBrowser initialized",
            mapOf("persistedEvents" to _stats.value.total)
        )
    }

    fun log(
        severity: Severity,
        category: String,
        message: String,
        details: Map<String, Any?> = emptyMap()
    ) {
        logInternal(severity, category, message, details, syncDiskWrite = false)
    }

    private fun logInternal(
        severity: Severity,
        category: String,
        message: String,
        details: Map<String, Any?>,
        syncDiskWrite: Boolean
    ) {
        val now = System.currentTimeMillis()
        val obj = JSONObject().apply {
            put("ts", formatIsoUtc(now))
            put("epochMs", now)
            put("severity", severity.name)
            put("category", category)
            put("message", message)
            if (details.isNotEmpty()) {
                val det = JSONObject()
                details.forEach { (k, v) ->
                    det.put(k, v ?: JSONObject.NULL)
                }
                put("details", det)
            }
        }

        val targetFile: File?
        synchronized(lock) {
            while (ring.size >= MAX_EVENTS) {
                ring.removeFirst()
            }
            ring.addLast(obj)
            updateStatsLocked()
            targetFile = logFile
        }

        val line = obj.toString() + "\n"
        if (targetFile != null) {
            val writeTask = Runnable {
                runCatching {
                    if (targetFile.exists() && targetFile.length() > MAX_FILE_BYTES) {
                        val kept = targetFile.readLines().takeLast(MAX_EVENTS / 2).joinToString("\n") + "\n"
                        targetFile.writeText(kept)
                    }
                    targetFile.appendText(line)
                }
            }
            if (syncDiskWrite) {
                writeTask.run()
            } else {
                ioExecutor.execute(writeTask)
            }
        }
    }

    fun exportJsonReport(): String {
        val snapshot: List<JSONObject>
        val vName: String
        val vCode: Int
        val dev: Map<String, Any?>
        synchronized(lock) {
            snapshot = ring.toList()
            vName = appVersionName
            vCode = appVersionCode
            dev = deviceInfo
        }
        return buildExportJson(snapshot, vName, vCode, dev)
    }

    fun writeShareableReportFile(context: Context): File {
        val out = File(context.cacheDir, "zeebrowser_diagnostics.json")
        out.writeText(exportJsonReport(), Charsets.UTF_8)
        return out
    }

    fun clear() {
        val targetFile: File?
        synchronized(lock) {
            ring.clear()
            updateStatsLocked()
            targetFile = logFile
        }
        if (targetFile != null) {
            ioExecutor.execute { runCatching { targetFile.delete() } }
        }
    }

    private fun updateStatsLocked() {
        var errors = 0
        var anomalies = 0
        var crashes = 0
        for (ev in ring) {
            when (ev.optString("severity")) {
                Severity.ERROR.name -> errors++
                Severity.ANOMALY.name -> anomalies++
                Severity.CRASH.name -> crashes++
            }
        }
        _stats.value = LogStats(
            total = ring.size,
            errors = errors,
            anomalies = anomalies,
            crashes = crashes
        )
    }

    private fun formatIsoUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    fun buildExportJson(
        events: List<JSONObject>,
        appVersionName: String,
        appVersionCode: Int,
        deviceInfo: Map<String, Any?>
    ): String {
        var errorCount = 0
        var anomalyCount = 0
        var crashCount = 0
        val arr = JSONArray()
        for (ev in events) {
            arr.put(ev)
            when (ev.optString("severity")) {
                Severity.ERROR.name -> errorCount++
                Severity.ANOMALY.name -> anomalyCount++
                Severity.CRASH.name -> crashCount++
            }
        }

        val devObj = JSONObject()
        deviceInfo.forEach { (k, v) -> devObj.put(k, v ?: JSONObject.NULL) }

        val root = JSONObject().apply {
            put("app", JSONObject().apply {
                put("name", "ZeeBrowser")
                put("versionName", appVersionName)
                put("versionCode", appVersionCode)
            })
            put("device", devObj)
            put("exportedAt", formatIsoUtc(System.currentTimeMillis()))
            put("summary", JSONObject().apply {
                put("totalEvents", events.size)
                put("errors", errorCount)
                put("anomalies", anomalyCount)
                put("crashes", crashCount)
            })
            put("events", arr)
        }
        return root.toString(2)
    }
}
