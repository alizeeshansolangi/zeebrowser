package com.zeebrowser.app.download

import java.net.URI

data class HlsVariant(
    val url: String,
    val bandwidth: Long,
    val resolution: String?,
    val label: String
)

data class HlsKeyInfo(
    val method: String,
    val uri: String?,
    val ivHex: String?
)

data class HlsSegment(
    val index: Int,
    val sequenceNumber: Long,
    val url: String,
    val durationSec: Double,
    val key: HlsKeyInfo?
)

data class HlsMediaPlaylist(
    val targetDurationSec: Int,
    val mediaSequence: Long,
    val initSegmentUrl: String?,
    val segments: List<HlsSegment>,
    val isEndList: Boolean
)

object HlsPlaylistParser {

    fun isMasterPlaylist(content: String): Boolean {
        return content.lineSequence().any { it.trimStart().startsWith("#EXT-X-STREAM-INF") }
    }

    fun parseMasterPlaylist(playlistUrl: String, content: String): List<HlsVariant> {
        val baseUri = runCatching { URI(playlistUrl) }.getOrNull()
        val lines = content.lines()
        val variants = mutableListOf<HlsVariant>()
        var pendingAttrLine: String? = null

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                pendingAttrLine = line.substringAfter("#EXT-X-STREAM-INF:")
            } else if (!line.startsWith("#") && pendingAttrLine != null) {
                val resolved = resolveUrl(baseUri, line)
                val bw = extractAttr(pendingAttrLine, "BANDWIDTH")?.toLongOrNull() ?: 0L
                val res = extractAttr(pendingAttrLine, "RESOLUTION")
                val name = extractQuotedAttr(pendingAttrLine, "NAME")
                val label = buildString {
                    if (!res.isNullOrBlank()) append(res)
                    else if (!name.isNullOrBlank()) append(name)
                    else append("Stream")
                    if (bw > 0L) {
                        val kbps = bw / 1000L
                        append(" (${kbps} kbps)")
                    }
                }
                variants += HlsVariant(
                    url = resolved,
                    bandwidth = bw,
                    resolution = res,
                    label = label
                )
                pendingAttrLine = null
            }
        }
        return variants.sortedByDescending { it.bandwidth }
    }

    fun parseMediaPlaylist(playlistUrl: String, content: String): HlsMediaPlaylist {
        val baseUri = runCatching { URI(playlistUrl) }.getOrNull()
        var targetDuration = 10
        var mediaSequence = 0L
        var initSegmentUrl: String? = null
        var currentKey: HlsKeyInfo? = null
        var pendingDuration = 0.0
        var isEndList = false
        val segments = mutableListOf<HlsSegment>()
        var idx = 0

        for (raw in content.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-TARGETDURATION:") -> {
                    targetDuration = line.substringAfter(":").trim().toIntOrNull() ?: 10
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(":").trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = extractQuotedAttr(line.substringAfter(":"), "URI")
                    if (!uri.isNullOrBlank()) {
                        initSegmentUrl = resolveUrl(baseUri, uri)
                    }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = line.substringAfter(":")
                    val method = extractAttr(attrs, "METHOD") ?: "NONE"
                    val keyUri = extractQuotedAttr(attrs, "URI")?.let { resolveUrl(baseUri, it) }
                    val iv = extractAttr(attrs, "IV")
                    currentKey = if (method.equals("NONE", ignoreCase = true)) {
                        null
                    } else {
                        HlsKeyInfo(method = method.uppercase(), uri = keyUri, ivHex = iv)
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDuration = line.substringAfter(":").substringBefore(",").trim().toDoubleOrNull() ?: 0.0
                }
                line == "#EXT-X-ENDLIST" -> {
                    isEndList = true
                }
                !line.startsWith("#") -> {
                    segments += HlsSegment(
                        index = idx,
                        sequenceNumber = mediaSequence + idx,
                        url = resolveUrl(baseUri, line),
                        durationSec = pendingDuration,
                        key = currentKey
                    )
                    idx++
                    pendingDuration = 0.0
                }
            }
        }

        return HlsMediaPlaylist(
            targetDurationSec = targetDuration,
            mediaSequence = mediaSequence,
            initSegmentUrl = initSegmentUrl,
            segments = segments,
            isEndList = isEndList
        )
    }

    private fun resolveUrl(base: URI?, relative: String): String {
        if (relative.startsWith("http://", true) || relative.startsWith("https://", true)) {
            return relative
        }
        if (base == null) return relative
        return runCatching { base.resolve(relative).toString() }.getOrDefault(relative)
    }

    private fun extractAttr(attrs: String, key: String): String? {
        val regex = Regex("""(?:^|,)\s*$key=([^,"\s]+)""")
        return regex.find(attrs)?.groupValues?.getOrNull(1)
    }

    private fun extractQuotedAttr(attrs: String, key: String): String? {
        val regex = Regex("""(?:^|,)\s*$key="([^"]+)"""")
        return regex.find(attrs)?.groupValues?.getOrNull(1)
    }
}
