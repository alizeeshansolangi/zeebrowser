package com.zeebrowser.app.data

import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

enum class SearchEngine(val displayName: String, val searchUrlTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s");

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return searchUrlTemplate.replace("%s", encoded)
    }

    companion object {
        fun fromName(name: String?): SearchEngine {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GOOGLE
        }
    }
}

enum class AccentTheme(val displayName: String) {
    AURORA_CYAN("Cyan Aurora"),
    EMERALD_MATRIX("Emerald Matrix"),
    CRIMSON_STEALTH("Crimson Stealth"),
    ROYAL_GOLD("Royal Gold");

    companion object {
        fun fromName(name: String?): AccentTheme {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AURORA_CYAN
        }
    }
}

enum class DnsProvider(val displayName: String, val dohEndpoint: String) {
    SYSTEM("System Default", ""),
    CLOUDFLARE("Cloudflare 1.1.1.1", "https://1.1.1.1/dns-query"),
    ADGUARD("AdGuard AdBlock DNS", "https://dns.adguard-dns.com/resolve"),
    QUAD9("Quad9 Security", "https://dns.quad9.net:5053/dns-query"),
    NEXTDNS("NextDNS", "https://dns.nextdns.io/dns-query");

    companion object {
        fun fromName(name: String?): DnsProvider {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SYSTEM
        }
    }
}

enum class BypassLevel(val level: Int, val shortLabel: String, val description: String) {
    NORMAL(0, "L0", "Normal browsing"),
    LEVEL_1_COMPAT(1, "L1", "L1: Compatibility (Ad-Shield off + App-wall hide)"),
    LEVEL_2_DESKTOP_DOH(2, "L2", "L2: NSFW App-Wall Bypass (Desktop View + Smart DoH)"),
    LEVEL_3_PROXY_TUNNEL(3, "L3", "L3: Deep Unblock (Desktop + Smart DoH + Proxy/Orbot)");

    fun next(): BypassLevel = when (this) {
        NORMAL -> LEVEL_1_COMPAT
        LEVEL_1_COMPAT -> LEVEL_2_DESKTOP_DOH
        LEVEL_2_DESKTOP_DOH -> LEVEL_3_PROXY_TUNNEL
        LEVEL_3_PROXY_TUNNEL -> NORMAL
    }
}

enum class BurnMode(val displayName: String, val description: String) {
    CURRENT_TAB_HISTORY(
        "Current Tab & History",
        "Closes the active tab and deletes its history & site cookies."
    ),
    ALL_TABS_AND_HISTORY(
        "All Tabs & History",
        "Wipes all open tabs, search & browsing history, cookies, and cache."
    ),
    FACTORY_CLEAN_SLATE(
        "Factory Clean Slate",
        "Wipes EVERYTHING: all tabs, history, bookmarks, userscripts, saved passwords, settings, and all downloads (normal & Vault)."
    );

    companion object {
        fun fromName(raw: String?): BurnMode =
            entries.firstOrNull { it.name == raw } ?: ALL_TABS_AND_HISTORY
    }
}

enum class SiteAdBlockMode(val code: Int, val label: String) {
    DEFAULT(0, "Standard"),
    STRICT(1, "Strict"),
    WHITELIST(2, "Off for Site");

    companion object {
        fun fromCode(code: Int): SiteAdBlockMode =
            entries.firstOrNull { it.code == code } ?: DEFAULT
    }
}

data class SiteRule(
    val host: String,
    val adBlockMode: SiteAdBlockMode = SiteAdBlockMode.DEFAULT,
    val blockThirdPartyCookies: Boolean = false,
    val muteAutoplay: Boolean = false,
    val autoShredCookies: Boolean = false
)

data class ZappedElement(
    val id: Long = 0L,
    val host: String,
    val cssSelector: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class ReaderArticle(
    val title: String,
    val byline: String,
    val paragraphs: List<String>,
    val url: String,
    val readTimeMinutes: Int
)

data class SavedLogin(
    val id: Long = 0L,
    val host: String,
    val url: String,
    val username: String,
    val encryptedPassword: String,
    val iv: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class PendingAppLaunch(
    val tabId: String,
    val host: String,
    val targetUri: String,
    val fallbackUrl: String?
)

data class PendingSaveLogin(
    val host: String,
    val url: String,
    val username: String,
    val password: String
)

enum class MediaType(val label: String) {
    VIDEO_HLS("HLS"),
    VIDEO_DASH("DASH"),
    VIDEO_DIRECT("VIDEO"),
    AUDIO("AUDIO"),
    FILE("FILE")
}

enum class DownloadCategory(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    APPS("Apps"),
    PRIVATE("Secure Vault");

    companion object {
        fun classify(fileName: String, mediaType: MediaType): DownloadCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when {
                mediaType == MediaType.VIDEO_HLS || mediaType == MediaType.VIDEO_DASH ||
                    mediaType == MediaType.VIDEO_DIRECT || ext in setOf("mp4", "mkv", "webm", "mov", "avi", "ts", "m4v") -> VIDEOS
                mediaType == MediaType.AUDIO || ext in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav") -> MUSIC
                ext in setOf("apk", "xapk", "apks") -> APPS
                else -> DOCUMENTS
            }
        }
    }
}

data class MediaVariantOption(
    val url: String,
    val label: String,
    val contentLength: Long = -1L
)

data class DetectedMedia(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val pageUrl: String = "",
    val title: String = "",
    val mimeType: String? = null,
    val mediaType: MediaType,
    val contentLength: Long = -1L,
    val cookies: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val origin: String? = null,
    val qualityLabel: String? = null,
    val thumbnailUrl: String? = null,
    val durationSec: Double = -1.0,
    val resolution: String? = null,
    val groupKey: String = "",
    val variants: List<MediaVariantOption> = emptyList(),
    val isPlaying: Boolean = false,
    val isVisible: Boolean = false,
    val detectedAt: Long = System.currentTimeMillis()
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "about:home",
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val detectedMedia: List<DetectedMedia> = emptyList(),
    val blockedAdCount: Int = 0,
    val pillDismissed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastActiveAt: Long = System.currentTimeMillis(),
    val isHibernated: Boolean = false,
    val bypassLevel: BypassLevel = BypassLevel.NORMAL,
    val isAdultSite: Boolean = false,
    val loadError: String? = null,
    val pendingRedirectUrl: String? = null
)

data class BookmarkItem(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val isPrivate: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class HistoryItem(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class UserScriptItem(
    val id: Long = 0L,
    val name: String,
    val matchPattern: String,
    val code: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

enum class DownloadStatus {
    QUEUED,
    PROBING,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED;

    val isActive: Boolean
        get() = this == QUEUED || this == PROBING || this == DOWNLOADING || this == MERGING
}

data class SegmentProgress(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long = 0L
) {
    val totalBytes: Long
        get() = if (endByte >= startByte) (endByte - startByte + 1L) else 0L
}

data class DownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val fileName: String,
    val savePath: String = "",
    val mediaType: MediaType = MediaType.FILE,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val threadCount: Int = 8,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val headersJson: String = "{}",
    val segments: List<SegmentProgress> = emptyList(),
    val hlsTotalSegments: Int = 0,
    val hlsDoneSegments: Int = 0,
    val isPrivate: Boolean = false,
    val isVaultFile: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
