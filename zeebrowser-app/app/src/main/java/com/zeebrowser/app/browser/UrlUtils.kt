package com.zeebrowser.app.browser

import com.zeebrowser.app.data.SearchEngine
import java.net.URI
import java.util.Locale

object UrlUtils {

    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")

    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "gbraid", "wbraid", "dclid", "msclkid",
        "igshid", "igsh", "si", "pp", "ref_src", "ref_url", "spm",
        "mc_cid", "mc_eid", "_hsenc", "_hsmi", "mkt_tok", "yclid",
        "tt_from", "share_id", "is_from_webapp", "sender_device", "rdt"
    )

    fun stripTrackingParams(url: String): Pair<String, Int> {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
            return trimmed to 0
        }
        val qIdx = trimmed.indexOf('?')
        if (qIdx < 0) return trimmed to 0

        val fragIdx = trimmed.indexOf('#', startIndex = qIdx)
        val base = trimmed.substring(0, qIdx)
        val query = if (fragIdx >= 0) trimmed.substring(qIdx + 1, fragIdx) else trimmed.substring(qIdx + 1)
        val fragment = if (fragIdx >= 0) trimmed.substring(fragIdx) else ""
        if (query.isEmpty()) return trimmed to 0

        var removed = 0
        val kept = mutableListOf<String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val key = part.substringBefore('=').lowercase(Locale.ROOT)
            if (key.startsWith("utm_") || TRACKING_PARAMS.contains(key)) {
                removed++
            } else {
                kept += part
            }
        }
        if (removed == 0) return trimmed to 0
        val newUrl = if (kept.isEmpty()) {
            "$base$fragment"
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
        return newUrl to removed
    }

    fun resolveInputToUrl(input: String, searchEngine: SearchEngine): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return "about:home"
        if (trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("about:blank", ignoreCase = true)
        ) {
            return trimmed.lowercase(Locale.ROOT)
        }
        if (SCHEME_REGEX.matches(trimmed)) {
            return trimmed
        }
        if (trimmed.startsWith("localhost", ignoreCase = true) ||
            trimmed.startsWith("127.0.0.1") ||
            trimmed.startsWith("192.168.") ||
            trimmed.startsWith("10.")
        ) {
            return "http://$trimmed"
        }
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            val parts = trimmed.split("/", limit = 2)[0]
            if (parts.isNotEmpty() && !parts.startsWith(".") && !parts.endsWith(".")) {
                return "https://$trimmed"
            }
        }
        return searchEngine.buildSearchUrl(trimmed)
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            URI(url.trim()).host?.lowercase(Locale.ROOT)?.removePrefix("www.")
        }.getOrNull()
    }

    fun sanitizeFileName(raw: String, fallback: String = "download.bin"): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
            .trim()
            .trim('.')
        return if (cleaned.isEmpty()) fallback else cleaned.take(180)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown size"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--"
        if (seconds < 60L) return "${seconds}s"
        val mins = seconds / 60L
        val secs = seconds % 60L
        if (mins < 60L) return "${mins}m ${secs}s"
        val hrs = mins / 60L
        val remMins = mins % 60L
        return "${hrs}h ${remMins}m"
    }
}
