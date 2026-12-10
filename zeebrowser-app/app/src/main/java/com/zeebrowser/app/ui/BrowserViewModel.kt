package com.zeebrowser.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import android.widget.Toast
import com.zeebrowser.app.ZeeBrowserApp
import com.zeebrowser.app.browser.AdBlockerEngine
import com.zeebrowser.app.browser.AdultSiteDetector
import com.zeebrowser.app.browser.BrowserProxyManager
import com.zeebrowser.app.browser.MediaSnifferEngine
import com.zeebrowser.app.browser.PasswordCrypto
import com.zeebrowser.app.browser.PasswordCsvCodec
import com.zeebrowser.app.browser.PlainLoginEntry
import com.zeebrowser.app.browser.TabWebViewManager
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.browser.VaultAuthHelper
import com.zeebrowser.app.browser.YouTubeStreamExtractor
import com.zeebrowser.app.data.AccentTheme
import com.zeebrowser.app.data.BookmarkItem
import com.zeebrowser.app.data.BrowserTab
import com.zeebrowser.app.data.BurnMode
import com.zeebrowser.app.data.BypassLevel
import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.data.DnsProvider
import com.zeebrowser.app.data.DownloadItem
import com.zeebrowser.app.data.HistoryItem
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.PendingAppLaunch
import com.zeebrowser.app.data.PendingSaveLogin
import com.zeebrowser.app.data.ReaderArticle
import com.zeebrowser.app.data.SavedLogin
import com.zeebrowser.app.data.SearchEngine
import com.zeebrowser.app.data.SiteAdBlockMode
import com.zeebrowser.app.data.SiteRule
import com.zeebrowser.app.data.UserScriptItem
import com.zeebrowser.app.download.HlsVariant
import com.zeebrowser.app.download.ParallelHttpDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class BrowserScreenRoute {
    BROWSER,
    TABS,
    DOWNLOADS,
    BOOKMARKS,
    HISTORY,
    USERSCRIPTS,
    PASSWORDS,
    SETTINGS
}

enum class ActiveSheet {
    NONE,
    MENU,
    MEDIA_GRABBER,
    SITE_SHIELD
}

class BrowserController(
    private val app: ZeeBrowserApp,
    private val activityContext: Context,
    private val onEnterFullscreen: (View, WebChromeClient.CustomViewCallback) -> Unit,
    private val onExitFullscreen: () -> Unit,
    private val onShowFileChooser: (ValueCallback<Array<Uri>>, Intent) -> Unit,
    private val onRequestPip: () -> Unit,
    private val onExitAppRequested: () -> Unit
) {
    val prefs = app.prefs
    val db = app.database
    val orchestrator = app.downloadOrchestrator
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _tabs = MutableStateFlow(listOf(BrowserTab()))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _route = MutableStateFlow(BrowserScreenRoute.BROWSER)
    val route: StateFlow<BrowserScreenRoute> = _route.asStateFlow()

    private val _sheet = MutableStateFlow(ActiveSheet.NONE)
    val sheet: StateFlow<ActiveSheet> = _sheet.asStateFlow()

    private val _findInPageVisible = MutableStateFlow(false)
    val findInPageVisible: StateFlow<Boolean> = _findInPageVisible.asStateFlow()

    private val _barsVisible = MutableStateFlow(true)
    val barsVisible: StateFlow<Boolean> = _barsVisible.asStateFlow()

    private val _zapperModeActive = MutableStateFlow(false)
    val zapperModeActive: StateFlow<Boolean> = _zapperModeActive.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _playingVaultDownload = MutableStateFlow<DownloadItem?>(null)
    val playingVaultDownload: StateFlow<DownloadItem?> = _playingVaultDownload.asStateFlow()

    private val _pendingAppLaunch = MutableStateFlow<PendingAppLaunch?>(null)
    val pendingAppLaunch: StateFlow<PendingAppLaunch?> = _pendingAppLaunch.asStateFlow()

    private val _pendingSaveLogin = MutableStateFlow<PendingSaveLogin?>(null)
    val pendingSaveLogin: StateFlow<PendingSaveLogin?> = _pendingSaveLogin.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(!prefs.vaultLockEnabled)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _bookmarks = MutableStateFlow(db.getAllBookmarks())
    val bookmarks: StateFlow<List<BookmarkItem>> = _bookmarks.asStateFlow()

    private val _history = MutableStateFlow(db.getHistory())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    private val _userScripts = MutableStateFlow(db.getAllUserScripts())
    val userScripts: StateFlow<List<UserScriptItem>> = _userScripts.asStateFlow()

    private val _savedLogins = MutableStateFlow(db.getAllSavedLogins())
    val savedLogins: StateFlow<List<SavedLogin>> = _savedLogins.asStateFlow()

    private val _siteRules = MutableStateFlow(db.getAllSiteRules())
    val siteRules: StateFlow<Map<String, SiteRule>> = _siteRules.asStateFlow()

    // Reactive preferences
    private val _adBlockEnabled = MutableStateFlow(prefs.adBlockEnabled)
    val adBlockEnabled: StateFlow<Boolean> = _adBlockEnabled.asStateFlow()

    private val _darkWebPages = MutableStateFlow(prefs.darkWebPages)
    val darkWebPages: StateFlow<Boolean> = _darkWebPages.asStateFlow()

    private val _searchEngine = MutableStateFlow(prefs.searchEngine)
    val searchEngine: StateFlow<SearchEngine> = _searchEngine.asStateFlow()

    private val _defaultThreads = MutableStateFlow(prefs.defaultThreads)
    val defaultThreads: StateFlow<Int> = _defaultThreads.asStateFlow()

    private val _blockPopups = MutableStateFlow(prefs.blockPopups)
    val blockPopups: StateFlow<Boolean> = _blockPopups.asStateFlow()

    private val _doNotTrack = MutableStateFlow(prefs.doNotTrack)
    val doNotTrack: StateFlow<Boolean> = _doNotTrack.asStateFlow()

    private val _clearIncognitoOnExit = MutableStateFlow(prefs.clearIncognitoOnExit)
    val clearIncognitoOnExit: StateFlow<Boolean> = _clearIncognitoOnExit.asStateFlow()

    private val _cleanLinksEnabled = MutableStateFlow(prefs.cleanLinksEnabled)
    val cleanLinksEnabled: StateFlow<Boolean> = _cleanLinksEnabled.asStateFlow()

    private val _vaultLockEnabled = MutableStateFlow(prefs.vaultLockEnabled)
    val vaultLockEnabled: StateFlow<Boolean> = _vaultLockEnabled.asStateFlow()

    private val _dnsProvider = MutableStateFlow(prefs.dnsProvider)
    val dnsProvider: StateFlow<DnsProvider> = _dnsProvider.asStateFlow()

    private val _antiFingerprintEnabled = MutableStateFlow(prefs.antiFingerprintEnabled)
    val antiFingerprintEnabled: StateFlow<Boolean> = _antiFingerprintEnabled.asStateFlow()

    private val _bottomAddressBar = MutableStateFlow(prefs.bottomAddressBar)
    val bottomAddressBar: StateFlow<Boolean> = _bottomAddressBar.asStateFlow()

    private val _autoHideBars = MutableStateFlow(prefs.autoHideBars)
    val autoHideBars: StateFlow<Boolean> = _autoHideBars.asStateFlow()

    private val _oledBlackEnabled = MutableStateFlow(prefs.oledBlackEnabled)
    val oledBlackEnabled: StateFlow<Boolean> = _oledBlackEnabled.asStateFlow()

    private val _accentTheme = MutableStateFlow(prefs.accentTheme)
    val accentTheme: StateFlow<AccentTheme> = _accentTheme.asStateFlow()

    private val _backgroundAudioEnabled = MutableStateFlow(prefs.backgroundAudioEnabled)
    val backgroundAudioEnabled: StateFlow<Boolean> = _backgroundAudioEnabled.asStateFlow()

    private val _videoGesturesEnabled = MutableStateFlow(prefs.videoGesturesEnabled)
    val videoGesturesEnabled: StateFlow<Boolean> = _videoGesturesEnabled.asStateFlow()

    private val _hibernationMinutes = MutableStateFlow(prefs.hibernationMinutes)
    val hibernationMinutes: StateFlow<Int> = _hibernationMinutes.asStateFlow()

    private val _wifiOnlyDownloads = MutableStateFlow(prefs.wifiOnlyDownloads)
    val wifiOnlyDownloads: StateFlow<Boolean> = _wifiOnlyDownloads.asStateFlow()

    private val _stayInBrowserEnabled = MutableStateFlow(prefs.stayInBrowserEnabled)
    val stayInBrowserEnabled: StateFlow<Boolean> = _stayInBrowserEnabled.asStateFlow()

    private val _redirectGuardEnabled = MutableStateFlow(prefs.redirectGuardEnabled)
    val redirectGuardEnabled: StateFlow<Boolean> = _redirectGuardEnabled.asStateFlow()

    private val _autoDetectAdultVault = MutableStateFlow(prefs.autoDetectAdultVault)
    val autoDetectAdultVault: StateFlow<Boolean> = _autoDetectAdultVault.asStateFlow()

    private val _flagSecureEnabled = MutableStateFlow(prefs.flagSecureEnabled)
    val flagSecureEnabled: StateFlow<Boolean> = _flagSecureEnabled.asStateFlow()

    private val _autoWipeIncognitoOnScreenOff = MutableStateFlow(prefs.autoWipeIncognitoOnScreenOff)
    val autoWipeIncognitoOnScreenOff: StateFlow<Boolean> = _autoWipeIncognitoOnScreenOff.asStateFlow()

    private val _ghostModeEnabled = MutableStateFlow(prefs.ghostModeEnabled)
    val ghostModeEnabled: StateFlow<Boolean> = _ghostModeEnabled.asStateFlow()

    private val _passwordAutoSaveOffer = MutableStateFlow(prefs.passwordAutoSaveOffer)
    val passwordAutoSaveOffer: StateFlow<Boolean> = _passwordAutoSaveOffer.asStateFlow()

    private val _proxyHostPort = MutableStateFlow(prefs.proxyHostPort)
    val proxyHostPort: StateFlow<String> = _proxyHostPort.asStateFlow()

    private val _proxyBypassHosts = MutableStateFlow(prefs.proxyBypassHosts)
    val proxyBypassHosts: StateFlow<String> = _proxyBypassHosts.asStateFlow()

    private val _customBlocklistUrl = MutableStateFlow(prefs.customBlocklistUrl)
    val customBlocklistUrl: StateFlow<String> = _customBlocklistUrl.asStateFlow()

    private val _customBlocklistCount = MutableStateFlow(0)
    val customBlocklistCount: StateFlow<Int> = _customBlocklistCount.asStateFlow()

    private val _burnMode = MutableStateFlow(prefs.burnMode)
    val burnMode: StateFlow<BurnMode> = _burnMode.asStateFlow()

    private val _showBurnConfirm = MutableStateFlow(false)
    val showBurnConfirm: StateFlow<Boolean> = _showBurnConfirm.asStateFlow()

    private val _pendingManualMedia = MutableStateFlow<DetectedMedia?>(null)
    val pendingManualMedia: StateFlow<DetectedMedia?> = _pendingManualMedia.asStateFlow()

    private val ghostVisitedHosts = mutableSetOf<String>()
    private var scrollAccumDy = 0
    private var lastBarToggleAt = 0L

    init {
        ioScope.launch {
            val domains = db.getCustomBlockedDomains()
            AdBlockerEngine.setCustomDomains(domains)
            _customBlocklistCount.value = domains.size
        }
    }

    val webViewManager = TabWebViewManager(
        context = activityContext,
        prefs = prefs,
        getScripts = { _userScripts.value },
        getSiteRule = { host -> _siteRules.value[host] },
        getZappedSelectors = { host -> db.getZappedSelectorsForHost(host) },
        getTabBypassLevel = { id -> _tabs.value.firstOrNull { it.id == id }?.bypassLevel ?: BypassLevel.NORMAL },
        onNavigationStarted = { tabId, newUrl ->
            _barsVisible.value = true
            _pendingSaveLogin.value = null
            if (prefs.ghostModeEnabled) {
                UrlUtils.extractHost(newUrl)?.let { ghostVisitedHosts += it }
            }
            updateTab(tabId) { t ->
                t.copy(
                    url = newUrl,
                    detectedMedia = emptyList(),
                    blockedAdCount = 0,
                    pillDismissed = false,
                    isAdultSite = AdultSiteDetector.isAdultHost(newUrl),
                    loadError = null,
                    pendingRedirectUrl = null,
                    lastActiveAt = System.currentTimeMillis()
                )
            }
            maybeExtractYouTube(tabId, newUrl)
        },
        onTabUpdated = { tabId, url, title, isLoading, progress, canBack, canForward ->
            updateTab(tabId) { t ->
                t.copy(
                    url = url?.takeIf { it.isNotBlank() && t.url != "about:home" } ?: t.url,
                    title = title?.takeIf { it.isNotBlank() } ?: t.title,
                    isLoading = isLoading ?: t.isLoading,
                    progress = progress ?: t.progress,
                    canGoBack = canBack,
                    canGoForward = canForward
                )
            }
        },
        onPageCommitted = { tabId, url, title ->
            val tab = _tabs.value.firstOrNull { it.id == tabId }
            if (tab != null && !tab.isIncognito && !prefs.ghostModeEnabled) {
                ioScope.launch {
                    db.addHistory(title, url)
                    _history.value = db.getHistory()
                }
            }
            maybeExtractYouTube(tabId, url)
        },
        onAdsBlockedBatch = { tabId, delta ->
            updateTab(tabId) { t -> t.copy(blockedAdCount = t.blockedAdCount + delta) }
        },
        onMediaDetected = { tabId, media ->
            updateTab(tabId) { t ->
                val merged = MediaSnifferEngine.deduplicateAndAdd(t.detectedMedia, media)
                t.copy(detectedMedia = merged)
            }
        },
        onDirectDownloadRequested = { media ->
            val currentTabId = _activeTabId.value
            updateTab(currentTabId) { t ->
                t.copy(
                    detectedMedia = MediaSnifferEngine.deduplicateAndAdd(t.detectedMedia, media),
                    pillDismissed = false
                )
            }
            _pendingManualMedia.value = media
            _sheet.value = ActiveSheet.MEDIA_GRABBER
        },
        onEnterFullscreen = onEnterFullscreen,
        onExitFullscreen = onExitFullscreen,
        onShowFileChooser = onShowFileChooser,
        onScrollDelta = { tabId, dy, scrollY ->
            if (tabId == _activeTabId.value && _autoHideBars.value && _sheet.value == ActiveSheet.NONE) {
                val now = System.currentTimeMillis()
                if (now - lastBarToggleAt >= 450L) {
                    if (scrollY <= 16) {
                        scrollAccumDy = 0
                        if (!_barsVisible.value) {
                            _barsVisible.value = true
                            lastBarToggleAt = now
                        }
                    } else if (kotlin.math.abs(dy) >= 4) {
                        if ((dy > 0 && scrollAccumDy < 0) || (dy < 0 && scrollAccumDy > 0)) {
                            scrollAccumDy = 0
                        }
                        scrollAccumDy += dy
                        if (scrollAccumDy >= 180 && scrollY > 160 && _barsVisible.value) {
                            _barsVisible.value = false
                            scrollAccumDy = 0
                            lastBarToggleAt = now
                        } else if (scrollAccumDy <= -140 && !_barsVisible.value) {
                            _barsVisible.value = true
                            scrollAccumDy = 0
                            lastBarToggleAt = now
                        }
                    }
                }
            }
        },
        onReaderArticleReady = { article -> _readerArticle.value = article },
        onElementZapped = { host, selector ->
            ioScope.launch { db.addZappedElement(host, selector) }
        },
        onExternalAppLaunchBlocked = { pending ->
            _pendingAppLaunch.value = pending
        },
        onRedirectBlocked = { tabId, blockedUrl ->
            updateTab(tabId) { it.copy(pendingRedirectUrl = blockedUrl) }
        },
        onLoadError = { tabId, err ->
            updateTab(tabId) { it.copy(loadError = err, isLoading = false) }
        },
        onAdultMetaDetected = { tabId ->
            updateTab(tabId) { it.copy(isAdultSite = true) }
        },
        onLoginSubmitted = { host, url, username, password ->
            if (prefs.passwordAutoSaveOffer) {
                _pendingSaveLogin.value = PendingSaveLogin(host, url, username, password)
            }
        }
    )

    private fun maybeExtractYouTube(tabId: String, url: String) {
        if (!YouTubeStreamExtractor.isYouTubeVideoUrl(url)) return
        ioScope.launch {
            val extracted = YouTubeStreamExtractor.extract(url)
            if (extracted.isNotEmpty()) {
                val currentUrl = _tabs.value.firstOrNull { it.id == tabId }?.url
                if (currentUrl == null || currentUrl == url || YouTubeStreamExtractor.extractVideoId(currentUrl) == YouTubeStreamExtractor.extractVideoId(url)) {
                    updateTab(tabId) { t ->
                        var merged = t.detectedMedia
                        for (item in extracted) {
                            merged = MediaSnifferEngine.deduplicateAndAdd(merged, item)
                        }
                        t.copy(detectedMedia = merged, pillDismissed = false)
                    }
                }
            }
        }
    }

    fun activeTab(): BrowserTab {
        val currentId = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == currentId } ?: _tabs.value.first()
    }

    fun getTabPreview(tabId: String): Bitmap? = webViewManager.getTabPreview(tabId)

    fun openTabGallery() {
        val tab = activeTab()
        if (tab.url != "about:home" && !tab.isHibernated) {
            webViewManager.captureTabPreview(tab.id)
        }
        hibernateInactiveTabs(forceNow = false)
        _sheet.value = ActiveSheet.NONE
        _route.value = BrowserScreenRoute.TABS
    }

    fun hibernateInactiveTabs(forceNow: Boolean) {
        val mins = prefs.hibernationMinutes
        if (!forceNow && mins <= 0) return
        val cutoff = System.currentTimeMillis() - (mins * 60_000L)
        val activeId = _activeTabId.value
        _tabs.value = _tabs.value.map { tab ->
            val shouldSleep = tab.id != activeId &&
                tab.url != "about:home" &&
                !tab.isHibernated &&
                (forceNow || tab.lastActiveAt < cutoff)
            if (shouldSleep) {
                webViewManager.destroyTabKeepPreview(tab.id)
                tab.copy(isHibernated = true, isLoading = false)
            } else {
                tab
            }
        }
    }

    fun switchAdjacentTab(delta: Int) {
        val list = _tabs.value
        if (list.size <= 1) return
        val idx = list.indexOfFirst { it.id == _activeTabId.value }.coerceAtLeast(0)
        val nextIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (nextIdx != idx) {
            switchTab(list[nextIdx].id)
        }
    }

    fun navigate(input: String, tabId: String = _activeTabId.value) {
        val activeEngine = if (prefs.ghostModeEnabled) SearchEngine.DUCKDUCKGO else prefs.searchEngine
        val resolvedRaw = UrlUtils.resolveInputToUrl(input, activeEngine)
        val resolved = if (prefs.cleanLinksEnabled) UrlUtils.stripTrackingParams(resolvedRaw).first else resolvedRaw
        _route.value = BrowserScreenRoute.BROWSER
        _sheet.value = ActiveSheet.NONE
        _findInPageVisible.value = false
        _barsVisible.value = true
        _pendingSaveLogin.value = null
        stopElementZapper()

        if (resolved == "about:home") {
            updateTab(tabId) {
                it.copy(
                    url = "about:home",
                    title = if (it.isIncognito) "Incognito Tab" else "New Tab",
                    isLoading = false,
                    progress = 0,
                    detectedMedia = emptyList(),
                    blockedAdCount = 0,
                    pillDismissed = false,
                    isHibernated = false,
                    isAdultSite = false,
                    loadError = null,
                    pendingRedirectUrl = null,
                    lastActiveAt = System.currentTimeMillis()
                )
            }
            webViewManager.loadUrl(tabId, "about:home", false)
            return
        }
        val desktop = _tabs.value.firstOrNull { it.id == tabId }?.isDesktopMode ?: false
        updateTab(tabId) {
            it.copy(
                url = resolved,
                title = UrlUtils.extractHost(resolved) ?: resolved,
                isLoading = true,
                progress = 10,
                detectedMedia = emptyList(),
                blockedAdCount = 0,
                pillDismissed = false,
                isHibernated = false,
                isAdultSite = AdultSiteDetector.isAdultHost(resolved),
                loadError = null,
                pendingRedirectUrl = null,
                lastActiveAt = System.currentTimeMillis()
            )
        }
        webViewManager.loadUrl(tabId, resolved, desktop)
        maybeExtractYouTube(tabId, resolved)
    }

    fun openUrlInNewTab(url: String, incognito: Boolean = false) {
        val current = activeTab()
        if (current.url != "about:home" && !current.isHibernated) {
            webViewManager.captureTabPreview(current.id)
        }
        val cleaned = if (prefs.cleanLinksEnabled && url != "about:home") {
            UrlUtils.stripTrackingParams(url).first
        } else {
            url
        }
        val tab = BrowserTab(
            url = cleaned,
            title = if (incognito) "Incognito Tab" else (UrlUtils.extractHost(cleaned) ?: "New Tab"),
            isIncognito = incognito,
            isAdultSite = AdultSiteDetector.isAdultHost(cleaned)
        )
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
        _route.value = BrowserScreenRoute.BROWSER
        _sheet.value = ActiveSheet.NONE
        _barsVisible.value = true
        if (cleaned != "about:home") {
            webViewManager.loadUrl(tab.id, cleaned, tab.isDesktopMode)
            maybeExtractYouTube(tab.id, cleaned)
        }
    }

    fun switchTab(tabId: String) {
        val current = activeTab()
        if (current.id != tabId && current.url != "about:home" && !current.isHibernated) {
            webViewManager.captureTabPreview(current.id)
        }
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        _activeTabId.value = tabId
        _barsVisible.value = true
        _sheet.value = ActiveSheet.NONE
        _route.value = BrowserScreenRoute.BROWSER
        updateTab(tabId) { it.copy(lastActiveAt = System.currentTimeMillis(), isHibernated = false) }
        if (target.isHibernated && target.url != "about:home") {
            webViewManager.loadUrl(tabId, target.url, target.isDesktopMode)
            maybeExtractYouTube(tabId, target.url)
        }
    }

    fun closeTab(tabId: String) {
        webViewManager.destroyTab(tabId)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab()
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                _activeTabId.value = remaining.last().id
            }
        }
    }

    fun closeAllTabs() {
        _tabs.value.forEach { webViewManager.destroyTab(it.id) }
        val fresh = BrowserTab()
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        _sheet.value = ActiveSheet.NONE
        _route.value = BrowserScreenRoute.BROWSER
    }

    // ---- 1-Tap Escalating Bypass Level (Normal -> L1 -> L2 -> L3) ----

    fun escalateBypassLevel() {
        val tab = activeTab()
        val next = tab.bypassLevel.next()
        val host = UrlUtils.extractHost(tab.url)
        DiagnosticLogger.log(
            DiagnosticLogger.Severity.INFO,
            "BYPASS_ESCALATE",
            "Escalating ${tab.bypassLevel.shortLabel} -> ${next.shortLabel}",
            mapOf("host" to (host ?: ""), "from" to tab.bypassLevel.name, "to" to next.name)
        )

        when (next) {
            BypassLevel.LEVEL_1_COMPAT -> {
                if (host != null) {
                    val prev = _siteRules.value[host] ?: SiteRule(host = host)
                    updateSiteRule(prev.copy(adBlockMode = SiteAdBlockMode.WHITELIST, blockThirdPartyCookies = false))
                }
                updateTab(tab.id) { it.copy(bypassLevel = next, isDesktopMode = false, loadError = null) }
                webViewManager.getExistingWebView(tab.id)?.let { wv ->
                    webViewManager.applyDesktopMode(wv, false)
                    webViewManager.applySiteRuleToWebView(wv, host, tab.id)
                    wv.reload()
                }
                Toast.makeText(activityContext, next.description, Toast.LENGTH_SHORT).show()
            }
            BypassLevel.LEVEL_2_DESKTOP_DOH -> {
                if (host != null) {
                    val prev = _siteRules.value[host] ?: SiteRule(host = host)
                    updateSiteRule(prev.copy(adBlockMode = SiteAdBlockMode.WHITELIST, blockThirdPartyCookies = false))
                }
                updateTab(tab.id) { it.copy(bypassLevel = next, isDesktopMode = true, loadError = null) }
                webViewManager.getExistingWebView(tab.id)?.let { wv ->
                    webViewManager.applyDesktopMode(wv, true)
                    webViewManager.applySiteRuleToWebView(wv, host, tab.id)
                    wv.reload()
                }
                Toast.makeText(activityContext, next.description, Toast.LENGTH_SHORT).show()
            }
            BypassLevel.LEVEL_3_PROXY_TUNNEL -> {
                if (host != null) {
                    val prev = _siteRules.value[host] ?: SiteRule(host = host)
                    updateSiteRule(prev.copy(adBlockMode = SiteAdBlockMode.WHITELIST, blockThirdPartyCookies = false))
                }
                ioScope.launch {
                    val reachable = BrowserProxyManager.isProxyReachable(prefs.proxyHostPort)
                    withContext(Dispatchers.Main) {
                        if (reachable) {
                            BrowserProxyManager.applyProxy(prefs.proxyHostPort, prefs.proxyBypassHosts) { applied ->
                                updateTab(tab.id) { it.copy(bypassLevel = next, isDesktopMode = true, loadError = null) }
                                webViewManager.getExistingWebView(tab.id)?.let { wv ->
                                    webViewManager.applyDesktopMode(wv, true)
                                    webViewManager.applySiteRuleToWebView(wv, host, tab.id)
                                    wv.reload()
                                }
                                val msg = if (applied) {
                                    "L3: Proxy Tunnel + Desktop Mode (${prefs.proxyHostPort})"
                                } else {
                                    "L3: Desktop + DoH Unblock (Proxy unavailable on device)"
                                }
                                Toast.makeText(activityContext, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            BrowserProxyManager.clearProxy {
                                updateTab(tab.id) { it.copy(bypassLevel = next, isDesktopMode = true, loadError = null) }
                                webViewManager.getExistingWebView(tab.id)?.let { wv ->
                                    webViewManager.applyDesktopMode(wv, true)
                                    webViewManager.applySiteRuleToWebView(wv, host, tab.id)
                                    wv.reload()
                                }
                                Toast.makeText(
                                    activityContext,
                                    "L3: Desktop + DoH Unblock (No local proxy on ${prefs.proxyHostPort}; start Orbot for Tor tunnel)",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            }
            BypassLevel.NORMAL -> {
                BrowserProxyManager.clearProxy {
                    if (host != null) {
                        val prev = _siteRules.value[host]
                        if (prev != null && prev.adBlockMode == SiteAdBlockMode.WHITELIST) {
                            updateSiteRule(prev.copy(adBlockMode = SiteAdBlockMode.DEFAULT))
                        }
                    }
                    updateTab(tab.id) { it.copy(bypassLevel = BypassLevel.NORMAL, isDesktopMode = false, loadError = null) }
                    webViewManager.getExistingWebView(tab.id)?.let { wv ->
                        webViewManager.applyDesktopMode(wv, false)
                        webViewManager.applySiteRuleToWebView(wv, host, tab.id)
                        wv.reload()
                    }
                    Toast.makeText(activityContext, "Reset to L0 Normal mode", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ---- 3-Level Emergency 🔥 Burn & Screen-Off Auto-Wipe ----

    fun requestBurnConfirm() {
        _sheet.value = ActiveSheet.NONE
        _showBurnConfirm.value = true
    }

    fun dismissBurnConfirm() {
        _showBurnConfirm.value = false
    }

    fun handleBurnLongPress() {
        val current = _burnMode.value
        if (current == BurnMode.FACTORY_CLEAN_SLATE) {
            // Extra safeguard: never factory-wipe downloads/passwords from a single accidental hold
            requestBurnConfirm()
        } else {
            executeBurn(current)
        }
    }

    fun panicBurnAll() = executeBurn(_burnMode.value)

    fun executeBurn(mode: BurnMode = _burnMode.value) {
        _showBurnConfirm.value = false
        _sheet.value = ActiveSheet.NONE
        _findInPageVisible.value = false
        _zapperModeActive.value = false
        _barsVisible.value = true
        DiagnosticLogger.log(
            DiagnosticLogger.Severity.INFO,
            "EMERGENCY_BURN",
            "Executing Emergency Burn",
            mapOf("mode" to mode.name)
        )

        when (mode) {
            BurnMode.CURRENT_TAB_HISTORY -> {
                val tab = activeTab()
                if (tab.url != "about:home") {
                    UrlUtils.extractHost(tab.url)?.let { host ->
                        webViewManager.shredCookiesForHosts(listOf(host))
                    }
                    webViewManager.getExistingWebView(tab.id)?.let { wv ->
                        wv.clearCache(true)
                        wv.clearHistory()
                    }
                    val burnedUrl = tab.url
                    ioScope.launch {
                        db.deleteHistoryByUrl(burnedUrl)
                        _history.value = db.getHistory()
                    }
                }
                closeTab(tab.id)
                _route.value = BrowserScreenRoute.BROWSER
                Toast.makeText(activityContext, "Burned current tab & history", Toast.LENGTH_SHORT).show()
            }

            BurnMode.ALL_TABS_AND_HISTORY -> {
                _tabs.value.forEach { webViewManager.destroyTab(it.id) }
                val fresh = BrowserTab()
                _tabs.value = listOf(fresh)
                _activeTabId.value = fresh.id
                if (_ghostModeEnabled.value) {
                    toggleGhostMode(false)
                }
                _pendingAppLaunch.value = null
                _pendingSaveLogin.value = null
                _pendingManualMedia.value = null
                _readerArticle.value = null
                _playingVaultDownload.value = null
                BrowserProxyManager.clearProxy()
                clearBrowsingData(clearCookies = true, clearCache = true, clearHistoryToo = true)
                runCatching {
                    WebViewDatabase.getInstance(activityContext).clearHttpAuthUsernamePassword()
                }
                _route.value = BrowserScreenRoute.BROWSER
                Toast.makeText(activityContext, "Burned all tabs, search & browsing history", Toast.LENGTH_SHORT).show()
            }

            BurnMode.FACTORY_CLEAN_SLATE -> {
                _tabs.value.forEach { webViewManager.destroyTab(it.id) }
                val fresh = BrowserTab()
                _tabs.value = listOf(fresh)
                _activeTabId.value = fresh.id

                ghostVisitedHosts.clear()
                _pendingAppLaunch.value = null
                _pendingSaveLogin.value = null
                _pendingManualMedia.value = null
                _readerArticle.value = null
                _playingVaultDownload.value = null

                BrowserProxyManager.clearProxy()
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                runCatching {
                    WebViewDatabase.getInstance(activityContext).clearHttpAuthUsernamePassword()
                }

                prefs.resetToFactoryDefaults()
                syncPrefsStateFromStorage()
                AdBlockerEngine.setCustomDomains(emptySet())
                _customBlocklistCount.value = 0

                _history.value = emptyList()
                _bookmarks.value = emptyList()
                _userScripts.value = emptyList()
                _savedLogins.value = emptyList()
                _siteRules.value = emptyMap()

                ioScope.launch {
                    PasswordCrypto.deleteHardwareKey()
                    orchestrator.wipeAllDownloadsZeroTrace()
                    db.factoryWipeAllTables()
                    DiagnosticLogger.clear()
                }

                _route.value = BrowserScreenRoute.BROWSER
                Toast.makeText(activityContext, "Factory Clean Slate complete: everything wiped", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun syncPrefsStateFromStorage() {
        _adBlockEnabled.value = prefs.adBlockEnabled
        _darkWebPages.value = prefs.darkWebPages
        _searchEngine.value = prefs.searchEngine
        _defaultThreads.value = prefs.defaultThreads
        _blockPopups.value = prefs.blockPopups
        _doNotTrack.value = prefs.doNotTrack
        _clearIncognitoOnExit.value = prefs.clearIncognitoOnExit
        _cleanLinksEnabled.value = prefs.cleanLinksEnabled
        _vaultLockEnabled.value = prefs.vaultLockEnabled
        _vaultUnlocked.value = !prefs.vaultLockEnabled
        _dnsProvider.value = prefs.dnsProvider
        _antiFingerprintEnabled.value = prefs.antiFingerprintEnabled
        _bottomAddressBar.value = prefs.bottomAddressBar
        _autoHideBars.value = prefs.autoHideBars
        _oledBlackEnabled.value = prefs.oledBlackEnabled
        _accentTheme.value = prefs.accentTheme
        _backgroundAudioEnabled.value = prefs.backgroundAudioEnabled
        _videoGesturesEnabled.value = prefs.videoGesturesEnabled
        _hibernationMinutes.value = prefs.hibernationMinutes
        _wifiOnlyDownloads.value = prefs.wifiOnlyDownloads
        _stayInBrowserEnabled.value = prefs.stayInBrowserEnabled
        _redirectGuardEnabled.value = prefs.redirectGuardEnabled
        _autoDetectAdultVault.value = prefs.autoDetectAdultVault
        _flagSecureEnabled.value = prefs.flagSecureEnabled
        _autoWipeIncognitoOnScreenOff.value = prefs.autoWipeIncognitoOnScreenOff
        _ghostModeEnabled.value = prefs.ghostModeEnabled
        _passwordAutoSaveOffer.value = prefs.passwordAutoSaveOffer
        _proxyHostPort.value = prefs.proxyHostPort
        _proxyBypassHosts.value = prefs.proxyBypassHosts
        _customBlocklistUrl.value = prefs.customBlocklistUrl
        _burnMode.value = prefs.burnMode
    }

    fun onScreenOff() {
        DiagnosticLogger.log(
            DiagnosticLogger.Severity.INFO,
            "SCREEN_OFF",
            "Screen turned off; closing Vault player & locking Vault"
        )
        closeVaultPlayer()
        lockVaultIfEnabled()
        if (prefs.autoWipeIncognitoOnScreenOff) {
            val incognitoIds = _tabs.value.filter { it.isIncognito }.map { it.id }
            if (incognitoIds.isNotEmpty()) {
                incognitoIds.forEach { webViewManager.destroyTab(it) }
                val remaining = _tabs.value.filterNot { it.isIncognito }
                if (remaining.isEmpty()) {
                    val fresh = BrowserTab()
                    _tabs.value = listOf(fresh)
                    _activeTabId.value = fresh.id
                } else {
                    _tabs.value = remaining
                    if (!_tabs.value.any { it.id == _activeTabId.value }) {
                        _activeTabId.value = remaining.last().id
                    }
                }
            }
        }
    }

    // ---- Universal Stay-in-Browser & Redirect Guard ----

    fun allowExternalLaunchOnce() {
        val pending = _pendingAppLaunch.value ?: return
        _pendingAppLaunch.value = null
        webViewManager.launchExternalUri(pending.targetUri)
    }

    fun alwaysAllowExternalHost() {
        val pending = _pendingAppLaunch.value ?: return
        _pendingAppLaunch.value = null
        prefs.allowedAppLaunchHosts = prefs.allowedAppLaunchHosts + pending.host
        webViewManager.launchExternalUri(pending.targetUri)
    }

    fun stayInBrowserFromPrompt() {
        val pending = _pendingAppLaunch.value ?: return
        _pendingAppLaunch.value = null
        if (!pending.fallbackUrl.isNullOrBlank()) {
            navigate(pending.fallbackUrl, pending.tabId)
        }
    }

    fun clearAllowedExternalHosts() {
        prefs.allowedAppLaunchHosts = emptySet()
        Toast.makeText(activityContext, "Reset allowed app-launch sites", Toast.LENGTH_SHORT).show()
    }

    fun allowPendingRedirect() {
        val tab = activeTab()
        val target = tab.pendingRedirectUrl ?: return
        updateTab(tab.id) { it.copy(pendingRedirectUrl = null) }
        webViewManager.loadUrl(tab.id, target, tab.isDesktopMode, allowRedirectOnce = true)
    }

    fun dismissPendingRedirect() {
        updateTab(_activeTabId.value) { it.copy(pendingRedirectUrl = null) }
    }

    // ---- Hardware-Encrypted Password Vault & Export/Import ----

    fun savePendingLogin() {
        val p = _pendingSaveLogin.value ?: return
        _pendingSaveLogin.value = null
        addSavedLogin(p.host, p.url, p.username, p.password, "")
        Toast.makeText(activityContext, "Login encrypted in Hardware Vault", Toast.LENGTH_SHORT).show()
    }

    fun dismissPendingLogin() {
        _pendingSaveLogin.value = null
    }

    fun addSavedLogin(host: String, url: String, username: String, password: String, note: String) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        val (cipher, iv) = PasswordCrypto.encrypt(password)
        ioScope.launch {
            db.upsertSavedLogin(
                SavedLogin(
                    host = cleanHost,
                    url = url,
                    username = username,
                    encryptedPassword = cipher,
                    iv = iv,
                    note = note
                )
            )
            _savedLogins.value = db.getAllSavedLogins()
        }
    }

    fun deleteSavedLogin(id: Long) {
        ioScope.launch {
            db.deleteSavedLogin(id)
            _savedLogins.value = db.getAllSavedLogins()
        }
    }

    fun fillSavedLoginWithBiometric(login: SavedLogin) {
        VaultAuthHelper.authenticate(
            context = activityContext,
            title = "Auto-Fill Login",
            subtitle = "Verify to fill credentials for ${login.host}",
            onSuccess = {
                val plain = PasswordCrypto.decrypt(login.encryptedPassword, login.iv)
                if (plain != null) {
                    webViewManager.fillCredentials(_activeTabId.value, login.username, plain)
                }
            },
            onError = { msg ->
                Toast.makeText(activityContext, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    fun exportPasswordsCsv(uri: Uri) {
        VaultAuthHelper.authenticate(
            context = activityContext,
            title = "Export Passwords (CSV)",
            subtitle = "Verify identity to export Chrome-compatible CSV",
            onSuccess = {
                ioScope.launch {
                    val entries = db.getAllSavedLogins().mapNotNull { row ->
                        val pw = PasswordCrypto.decrypt(row.encryptedPassword, row.iv) ?: return@mapNotNull null
                        PlainLoginEntry(row.host, row.url, row.username, pw, row.note)
                    }
                    val csv = PasswordCsvCodec.toChromeCsv(entries)
                    runCatching {
                        activityContext.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        }
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            activityContext,
                            "Exported ${entries.size} logins. Import into Chrome/Google and delete the CSV right away!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onError = { msg -> Toast.makeText(activityContext, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    fun importPasswordsCsv(uri: Uri) {
        ioScope.launch {
            val raw = runCatching {
                activityContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            val entries = PasswordCsvCodec.parseChromeCsv(raw)
            for (e in entries) {
                val host = UrlUtils.extractHost(e.url) ?: e.name.lowercase()
                val (cipher, iv) = PasswordCrypto.encrypt(e.password)
                db.upsertSavedLogin(SavedLogin(host = host, url = e.url, username = e.username, encryptedPassword = cipher, iv = iv, note = e.note))
            }
            _savedLogins.value = db.getAllSavedLogins()
            withContext(Dispatchers.Main) {
                Toast.makeText(activityContext, "Imported ${entries.size} encrypted logins", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportEncryptedBackup(uri: Uri, passphrase: String) {
        if (passphrase.length < 4) {
            Toast.makeText(activityContext, "Passphrase must be at least 4 characters", Toast.LENGTH_SHORT).show()
            return
        }
        VaultAuthHelper.authenticate(
            context = activityContext,
            title = "Export Encrypted Vault",
            subtitle = "Verify identity to export .zeebackup",
            onSuccess = {
                ioScope.launch {
                    val arr = JSONArray()
                    for (row in db.getAllSavedLogins()) {
                        val pw = PasswordCrypto.decrypt(row.encryptedPassword, row.iv) ?: continue
                        arr.put(
                            JSONObject().apply {
                                put("host", row.host)
                                put("url", row.url)
                                put("username", row.username)
                                put("password", pw)
                                put("note", row.note)
                            }
                        )
                    }
                    val blob = PasswordCrypto.encryptWithPassphrase(arr.toString(), passphrase)
                    runCatching {
                        activityContext.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(blob.toByteArray(Charsets.UTF_8))
                        }
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(activityContext, "Encrypted .zeebackup saved (${arr.length()} logins)", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onError = { msg -> Toast.makeText(activityContext, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    fun importEncryptedBackup(uri: Uri, passphrase: String) {
        ioScope.launch {
            val raw = runCatching {
                activityContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            val plainJson = PasswordCrypto.decryptWithPassphrase(raw, passphrase)
            if (plainJson == null) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(activityContext, "Wrong passphrase or invalid backup file", Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            var imported = 0
            runCatching {
                val arr = JSONArray(plainJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val host = obj.optString("host")
                    val pw = obj.optString("password")
                    if (host.isNotBlank() && pw.isNotEmpty()) {
                        val (cipher, iv) = PasswordCrypto.encrypt(pw)
                        db.upsertSavedLogin(
                            SavedLogin(
                                host = host,
                                url = obj.optString("url", "https://$host"),
                                username = obj.optString("username", ""),
                                encryptedPassword = cipher,
                                iv = iv,
                                note = obj.optString("note", "")
                            )
                        )
                        imported++
                    }
                }
            }
            _savedLogins.value = db.getAllSavedLogins()
            withContext(Dispatchers.Main) {
                Toast.makeText(activityContext, "Restored $imported logins into Hardware Vault", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---- Custom Blocklist Import ----

    fun fetchAndApplyCustomBlocklist(url: String) {
        val clean = url.trim()
        prefs.customBlocklistUrl = clean
        _customBlocklistUrl.value = clean
        if (clean.isBlank()) {
            ioScope.launch {
                db.replaceCustomBlockedDomains(emptySet())
                AdBlockerEngine.setCustomDomains(emptySet())
                _customBlocklistCount.value = 0
            }
            return
        }
        ioScope.launch {
            val result = runCatching {
                val client = ParallelHttpDownloader.defaultHttpClient()
                client.newCall(Request.Builder().url(clean).get().build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
            }
            result.onSuccess { body ->
                val domains = AdBlockerEngine.parseBlocklistText(body)
                db.replaceCustomBlockedDomains(domains)
                AdBlockerEngine.setCustomDomains(domains)
                _customBlocklistCount.value = domains.size
                withContext(Dispatchers.Main) {
                    Toast.makeText(activityContext, "Loaded ${domains.size} custom blocked domains", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    Toast.makeText(activityContext, "Blocklist fetch failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ---- Navigation / History / Vault ----

    fun goBack(): Boolean {
        val tab = activeTab()
        if (tab.url == "about:home") return false
        val wv = webViewManager.getExistingWebView(tab.id)
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            return true
        }
        navigate("about:home", tab.id)
        return true
    }

    fun goForward() {
        val tab = activeTab()
        webViewManager.getExistingWebView(tab.id)?.let { wv ->
            if (wv.canGoForward()) wv.goForward()
        }
    }

    fun getBackHistoryEntries(): List<Pair<Int, String>> = webViewManager.getBackHistoryEntries(_activeTabId.value)

    fun jumpHistorySteps(steps: Int) = webViewManager.goBackOrForward(_activeTabId.value, steps)

    fun reloadOrStop() {
        val tab = activeTab()
        if (tab.url == "about:home") return
        val wv = webViewManager.getExistingWebView(tab.id) ?: return
        if (tab.isLoading) {
            wv.stopLoading()
            updateTab(tab.id) { it.copy(isLoading = false, progress = 100) }
        } else {
            updateTab(tab.id) { it.copy(detectedMedia = emptyList(), blockedAdCount = 0, pillDismissed = false, loadError = null) }
            wv.reload()
            maybeExtractYouTube(tab.id, tab.url)
        }
    }

    fun clearDetectedMediaForActiveTab() {
        updateTab(_activeTabId.value) { it.copy(detectedMedia = emptyList(), pillDismissed = false) }
        _pendingManualMedia.value = null
    }

    fun toggleDesktopMode() {
        val tab = activeTab()
        val next = !tab.isDesktopMode
        updateTab(tab.id) { it.copy(isDesktopMode = next) }
        webViewManager.getExistingWebView(tab.id)?.let { wv ->
            webViewManager.applyDesktopMode(wv, next)
            if (tab.url != "about:home") wv.reload()
        }
        _sheet.value = ActiveSheet.NONE
    }

    fun cleanUrlForShare(url: String): String {
        return if (prefs.cleanLinksEnabled) UrlUtils.stripTrackingParams(url).first else url
    }

    fun updateSiteRule(rule: SiteRule) {
        _siteRules.value = _siteRules.value.toMutableMap().apply { put(rule.host, rule) }
        ioScope.launch { db.upsertSiteRule(rule) }
        val tab = activeTab()
        webViewManager.getExistingWebView(tab.id)?.let { wv ->
            webViewManager.applySiteRuleToWebView(wv, rule.host)
        }
    }

    fun zappedCountForHost(host: String): Int = db.getZappedSelectorsForHost(host).size

    fun clearZappedElements(host: String) {
        ioScope.launch { db.clearZappedElementsForHost(host) }
        webViewManager.getExistingWebView(_activeTabId.value)?.reload()
    }

    fun startElementZapper() {
        _sheet.value = ActiveSheet.NONE
        _zapperModeActive.value = true
        webViewManager.activateElementZapper(_activeTabId.value)
    }

    fun stopElementZapper() {
        if (_zapperModeActive.value) {
            _zapperModeActive.value = false
            webViewManager.deactivateElementZapper(_activeTabId.value)
        }
    }

    fun openReaderMode() {
        _sheet.value = ActiveSheet.NONE
        webViewManager.triggerReaderMode(_activeTabId.value)
    }

    fun closeReaderMode() {
        _readerArticle.value = null
    }

    fun exportPageToPdf(context: Context = activityContext) {
        _readerArticle.value = null
        _sheet.value = ActiveSheet.NONE
        webViewManager.exportCurrentPageToPdf(_activeTabId.value, context)
    }

    fun openVaultPlayer(item: DownloadItem) {
        DiagnosticLogger.log(
            DiagnosticLogger.Severity.INFO,
            "VAULT_PLAYER",
            "Requested Vault playback",
            mapOf("fileName" to item.fileName, "vaultLocked" to (_vaultLockEnabled.value && !_vaultUnlocked.value))
        )
        if (_vaultLockEnabled.value && !_vaultUnlocked.value) {
            unlockVault { ok ->
                if (ok) _playingVaultDownload.value = item
            }
        } else {
            _playingVaultDownload.value = item
        }
    }

    fun closeVaultPlayer() {
        if (_playingVaultDownload.value != null) {
            DiagnosticLogger.log(DiagnosticLogger.Severity.INFO, "VAULT_PLAYER", "Closed Vault player")
        }
        _playingVaultDownload.value = null
    }

    fun requestPip() {
        _sheet.value = ActiveSheet.NONE
        onRequestPip()
    }

    fun unlockVault(onResult: (Boolean) -> Unit = {}) {
        VaultAuthHelper.authenticate(
            context = activityContext,
            onSuccess = {
                _vaultUnlocked.value = true
                DiagnosticLogger.log(DiagnosticLogger.Severity.INFO, "VAULT", "Secure Vault unlocked")
                onResult(true)
            },
            onError = { msg ->
                DiagnosticLogger.log(DiagnosticLogger.Severity.WARN, "VAULT", "Vault unlock denied: $msg")
                onResult(false)
            }
        )
    }

    fun lockVaultIfEnabled() {
        _playingVaultDownload.value = null
        if (_vaultLockEnabled.value) {
            _vaultUnlocked.value = false
        }
    }

    fun lockVaultNow() {
        if (!_vaultLockEnabled.value) {
            prefs.vaultLockEnabled = true
            _vaultLockEnabled.value = true
        }
        _playingVaultDownload.value = null
        _vaultUnlocked.value = false
        DiagnosticLogger.log(DiagnosticLogger.Severity.INFO, "VAULT", "Secure Vault locked by user")
        Toast.makeText(activityContext, "Secure Vault locked", Toast.LENGTH_SHORT).show()
    }

    fun deleteDownloadPermanently(id: String) {
        ioScope.launch {
            val erasedFromStorage = orchestrator.zeroTraceDelete(id)
            withContext(Dispatchers.Main) {
                val msg = if (erasedFromStorage) {
                    "Permanently deleted from phone"
                } else {
                    "Removed from list (storage file already absent/protected)"
                }
                Toast.makeText(activityContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportDiagnosticLogsToUri(uri: Uri) {
        ioScope.launch {
            val json = DiagnosticLogger.exportJsonReport()
            val ok = runCatching {
                activityContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    activityContext,
                    if (ok) "Diagnostic JSON saved" else "Failed to save diagnostic JSON",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun toggleBookmarkCurrentPage() {
        val tab = activeTab()
        if (tab.url == "about:home") return
        ioScope.launch {
            if (db.isBookmarked(tab.url)) {
                db.removeBookmarkByUrl(tab.url)
            } else {
                db.addBookmark(tab.title, tab.url)
            }
            _bookmarks.value = db.getAllBookmarks()
        }
    }

    fun addBookmark(title: String, url: String) {
        val resolved = UrlUtils.resolveInputToUrl(url, prefs.searchEngine)
        ioScope.launch {
            db.addBookmark(title, resolved)
            _bookmarks.value = db.getAllBookmarks()
        }
    }

    fun removeBookmark(id: Long) {
        ioScope.launch {
            db.removeBookmarkById(id)
            _bookmarks.value = db.getAllBookmarks()
        }
    }

    fun searchHistory(query: String) {
        ioScope.launch { _history.value = db.getHistory(query) }
    }

    fun deleteHistoryItem(id: Long) {
        ioScope.launch {
            db.deleteHistoryItem(id)
            _history.value = db.getHistory()
        }
    }

    fun clearHistory() {
        ioScope.launch {
            db.clearHistory()
            _history.value = emptyList()
        }
    }

    fun upsertUserScript(script: UserScriptItem) {
        ioScope.launch {
            db.upsertUserScript(script)
            _userScripts.value = db.getAllUserScripts()
        }
    }

    fun toggleUserScript(id: Long, enabled: Boolean) {
        ioScope.launch {
            db.toggleUserScript(id, enabled)
            _userScripts.value = db.getAllUserScripts()
        }
    }

    fun deleteUserScript(id: Long) {
        ioScope.launch {
            db.deleteUserScript(id)
            _userScripts.value = db.getAllUserScripts()
        }
    }

    // ---- Preference Setters ----

    fun setAdBlockEnabled(enabled: Boolean) {
        prefs.adBlockEnabled = enabled
        _adBlockEnabled.value = enabled
    }

    fun setDarkWebPages(enabled: Boolean) {
        prefs.darkWebPages = enabled
        _darkWebPages.value = enabled
        webViewManager.applyDarkWebPagesToAll(enabled)
    }

    fun setSearchEngine(engine: SearchEngine) {
        prefs.searchEngine = engine
        _searchEngine.value = engine
    }

    fun setDefaultThreads(threads: Int) {
        prefs.defaultThreads = threads.coerceIn(1, 16)
        _defaultThreads.value = prefs.defaultThreads
    }

    fun setBlockPopups(block: Boolean) {
        prefs.blockPopups = block
        _blockPopups.value = block
        webViewManager.applyPopupSettingToAll(block)
    }

    fun setDoNotTrack(enabled: Boolean) {
        prefs.doNotTrack = enabled
        _doNotTrack.value = enabled
    }

    fun setClearIncognitoOnExit(enabled: Boolean) {
        prefs.clearIncognitoOnExit = enabled
        _clearIncognitoOnExit.value = enabled
    }

    fun setCleanLinksEnabled(enabled: Boolean) {
        prefs.cleanLinksEnabled = enabled
        _cleanLinksEnabled.value = enabled
    }

    fun setVaultLockEnabled(enabled: Boolean) {
        prefs.vaultLockEnabled = enabled
        _vaultLockEnabled.value = enabled
        _vaultUnlocked.value = !enabled
    }

    fun setDnsProvider(provider: DnsProvider) {
        prefs.dnsProvider = provider
        _dnsProvider.value = provider
    }

    fun setAntiFingerprintEnabled(enabled: Boolean) {
        prefs.antiFingerprintEnabled = enabled
        _antiFingerprintEnabled.value = enabled
    }

    fun setBottomAddressBar(enabled: Boolean) {
        prefs.bottomAddressBar = enabled
        _bottomAddressBar.value = enabled
    }

    fun setAutoHideBars(enabled: Boolean) {
        prefs.autoHideBars = enabled
        _autoHideBars.value = enabled
        if (!enabled) _barsVisible.value = true
    }

    fun setOledBlackEnabled(enabled: Boolean) {
        prefs.oledBlackEnabled = enabled
        _oledBlackEnabled.value = enabled
    }

    fun setAccentTheme(theme: AccentTheme) {
        prefs.accentTheme = theme
        _accentTheme.value = theme
    }

    fun setBackgroundAudioEnabled(enabled: Boolean) {
        prefs.backgroundAudioEnabled = enabled
        _backgroundAudioEnabled.value = enabled
    }

    fun setVideoGesturesEnabled(enabled: Boolean) {
        prefs.videoGesturesEnabled = enabled
        _videoGesturesEnabled.value = enabled
    }

    fun setHibernationMinutes(minutes: Int) {
        prefs.hibernationMinutes = minutes
        _hibernationMinutes.value = minutes
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        prefs.wifiOnlyDownloads = enabled
        _wifiOnlyDownloads.value = enabled
    }

    fun setStayInBrowserEnabled(enabled: Boolean) {
        prefs.stayInBrowserEnabled = enabled
        _stayInBrowserEnabled.value = enabled
    }

    fun setRedirectGuardEnabled(enabled: Boolean) {
        prefs.redirectGuardEnabled = enabled
        _redirectGuardEnabled.value = enabled
    }

    fun setAutoDetectAdultVault(enabled: Boolean) {
        prefs.autoDetectAdultVault = enabled
        _autoDetectAdultVault.value = enabled
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.flagSecureEnabled = enabled
        _flagSecureEnabled.value = enabled
    }

    fun setAutoWipeIncognitoOnScreenOff(enabled: Boolean) {
        prefs.autoWipeIncognitoOnScreenOff = enabled
        _autoWipeIncognitoOnScreenOff.value = enabled
    }

    fun toggleGhostMode(enabled: Boolean) {
        if (!enabled && ghostVisitedHosts.isNotEmpty()) {
            webViewManager.shredCookiesForHosts(ghostVisitedHosts.toList())
            ghostVisitedHosts.clear()
            Toast.makeText(activityContext, "Ghost session cookies shredded", Toast.LENGTH_SHORT).show()
        } else if (enabled) {
            Toast.makeText(activityContext, "Ghost Mode ON: DuckDuckGo + Decoy Referer", Toast.LENGTH_SHORT).show()
        }
        prefs.ghostModeEnabled = enabled
        _ghostModeEnabled.value = enabled
    }

    fun setPasswordAutoSaveOffer(enabled: Boolean) {
        prefs.passwordAutoSaveOffer = enabled
        _passwordAutoSaveOffer.value = enabled
    }

    fun setProxyConfig(hostPort: String, bypassHosts: String) {
        prefs.proxyHostPort = hostPort
        prefs.proxyBypassHosts = bypassHosts
        _proxyHostPort.value = prefs.proxyHostPort
        _proxyBypassHosts.value = prefs.proxyBypassHosts
    }

    fun setBurnMode(mode: BurnMode) {
        prefs.burnMode = mode
        _burnMode.value = mode
    }

    fun clearBrowsingData(clearCookies: Boolean, clearCache: Boolean, clearHistoryToo: Boolean) {
        if (clearCookies) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
        if (clearCache) {
            _tabs.value.forEach { tab ->
                webViewManager.getExistingWebView(tab.id)?.clearCache(true)
            }
        }
        if (clearHistoryToo) {
            clearHistory()
        }
    }

    fun dismissMediaPill() {
        updateTab(_activeTabId.value) { it.copy(pillDismissed = true) }
    }

    fun openRoute(target: BrowserScreenRoute) {
        _sheet.value = ActiveSheet.NONE
        _route.value = target
    }

    fun openSheet(target: ActiveSheet) {
        if (target != ActiveSheet.MEDIA_GRABBER) {
            _pendingManualMedia.value = null
        }
        _sheet.value = target
    }

    fun toggleFindInPage(show: Boolean) {
        _findInPageVisible.value = show
        _sheet.value = ActiveSheet.NONE
        if (!show) {
            webViewManager.getExistingWebView(_activeTabId.value)?.clearMatches()
        }
    }

    fun findInPage(query: String) {
        val wv = webViewManager.getExistingWebView(_activeTabId.value) ?: return
        if (query.isBlank()) {
            wv.clearMatches()
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(forward: Boolean) {
        webViewManager.getExistingWebView(_activeTabId.value)?.findNext(forward)
    }

    suspend fun probeHlsVariants(media: DetectedMedia): List<HlsVariant> {
        val liveCookies = media.cookies ?: runCatching { CookieManager.getInstance().getCookie(media.url) }.getOrNull()
        val headers = buildMap {
            liveCookies?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
            media.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
            media.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
            media.origin?.takeIf { it.isNotBlank() }?.let { put("Origin", it) }
        }
        return orchestrator.probeHlsVariants(media.url, headers)
    }

    fun startDownloadFromMedia(
        media: DetectedMedia,
        overrideUrl: String? = null,
        customFileName: String,
        threads: Int,
        saveToVault: Boolean
    ) {
        val finalUrl = overrideUrl ?: media.url
        val liveCookies = media.cookies
            ?: runCatching { CookieManager.getInstance().getCookie(finalUrl) }.getOrNull()
        val finalType = if (overrideUrl != null && finalUrl.contains(".m3u8", true)) {
            MediaType.VIDEO_HLS
        } else {
            media.mediaType
        }
        val activeIsPrivate = activeTab().isIncognito || saveToVault
        orchestrator.enqueueDownload(
            url = finalUrl,
            fileName = customFileName,
            mediaType = finalType,
            threadCount = threads,
            cookies = liveCookies,
            referer = media.referer,
            userAgent = media.userAgent,
            origin = media.origin,
            isPrivate = activeIsPrivate,
            saveToVault = saveToVault
        )
        _pendingManualMedia.value = null
        _sheet.value = ActiveSheet.NONE
        _route.value = BrowserScreenRoute.DOWNLOADS
    }

    fun startDirectUrlDownload(url: String, fileName: String, threads: Int, saveToVault: Boolean = false) {
        val resolved = UrlUtils.resolveInputToUrl(url, prefs.searchEngine)
        val type = if (resolved.contains(".m3u8", true)) MediaType.VIDEO_HLS else MediaType.FILE
        orchestrator.enqueueDownload(
            url = resolved,
            fileName = fileName,
            mediaType = type,
            threadCount = threads,
            isPrivate = saveToVault,
            saveToVault = saveToVault
        )
    }

    fun shutdownForZeroBatteryDrain(finishActivity: Boolean) {
        val hadIncognito = _tabs.value.any { it.isIncognito }
        if (hadIncognito && prefs.clearIncognitoOnExit) {
            WebStorage.getInstance().deleteAllData()
        }
        val shredHosts = (_siteRules.value.values.filter { it.autoShredCookies }.map { it.host } + ghostVisitedHosts).distinct()
        if (shredHosts.isNotEmpty()) {
            webViewManager.shredCookiesForHosts(shredHosts)
        }
        BrowserProxyManager.clearProxy()
        webViewManager.destroyAllAndPauseTimers()
        if (finishActivity) {
            onExitAppRequested()
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.value = _tabs.value.map { if (it.id == tabId) transform(it) else it }
    }
}
