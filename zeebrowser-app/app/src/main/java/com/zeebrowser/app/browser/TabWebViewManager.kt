package com.zeebrowser.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.zeebrowser.app.data.BrowserPrefs
import com.zeebrowser.app.data.BypassLevel
import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.data.DnsProvider
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.PendingAppLaunch
import com.zeebrowser.app.data.ReaderArticle
import com.zeebrowser.app.data.SiteAdBlockMode
import com.zeebrowser.app.data.SiteRule
import com.zeebrowser.app.data.UserScriptItem
import com.zeebrowser.app.download.DoHDns
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ObservableWebView(
    context: Context,
    private val onScrollDelta: (dy: Int, scrollY: Int) -> Unit
) : WebView(context) {

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        onScrollDelta(t - oldt, t)
    }
}

class TabWebViewManager(
    private val context: Context,
    private val prefs: BrowserPrefs,
    private val getScripts: () -> List<UserScriptItem>,
    private val getSiteRule: (host: String) -> SiteRule?,
    private val getZappedSelectors: (host: String) -> List<String>,
    private val getTabBypassLevel: (tabId: String) -> BypassLevel,
    private val onNavigationStarted: (tabId: String, newUrl: String) -> Unit,
    private val onTabUpdated: (tabId: String, url: String?, title: String?, isLoading: Boolean?, progress: Int?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onPageCommitted: (tabId: String, url: String, title: String) -> Unit,
    private val onAdsBlockedBatch: (tabId: String, delta: Int) -> Unit,
    private val onMediaDetected: (tabId: String, media: DetectedMedia) -> Unit,
    private val onDirectDownloadRequested: (DetectedMedia) -> Unit,
    private val onEnterFullscreen: (View, WebChromeClient.CustomViewCallback) -> Unit,
    private val onExitFullscreen: () -> Unit,
    private val onShowFileChooser: (ValueCallback<Array<Uri>>, Intent) -> Unit,
    private val onScrollDelta: (tabId: String, dy: Int, scrollY: Int) -> Unit,
    private val onReaderArticleReady: (ReaderArticle) -> Unit,
    private val onElementZapped: (host: String, selector: String) -> Unit,
    private val onExternalAppLaunchBlocked: (PendingAppLaunch) -> Unit,
    private val onRedirectBlocked: (tabId: String, blockedUrl: String) -> Unit,
    private val onLoadError: (tabId: String, errorDesc: String) -> Unit,
    private val onAdultMetaDetected: (tabId: String) -> Unit,
    private val onLoginSubmitted: (host: String, url: String, username: String, password: String) -> Unit
) {

    private val webViews = mutableMapOf<String, ObservableWebView>()
    private val tabUrls = ConcurrentHashMap<String, String>()
    private val tabPreviews = ConcurrentHashMap<String, Bitmap>()
    private val pendingAdCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val lastAdFlushTime = ConcurrentHashMap<String, AtomicLong>()
    private val allowedRedirectBypass = ConcurrentHashMap<String, String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var defaultMobileUserAgent: String? = null
    private val dohInterceptor = WebViewDoHInterceptor(
        DoHDns { if (prefs.dnsProvider != DnsProvider.SYSTEM) prefs.dnsProvider else DnsProvider.CLOUDFLARE }
    )

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val PREVIEW_WIDTH = 260
        private const val PREVIEW_HEIGHT = 380
        private const val DECOY_REFERER = "https://en.wikipedia.org/wiki/Cell_biology"
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(tabId: String, desktopMode: Boolean): WebView {
        val existing = webViews[tabId]
        if (existing != null) {
            applyDesktopMode(existing, desktopMode)
            return existing
        }

        val webView = ObservableWebView(context) { dy, scrollY ->
            onScrollDelta(tabId, dy, scrollY)
        }.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_NEVER
            isNestedScrollingEnabled = false
            if (defaultMobileUserAgent == null) {
                defaultMobileUserAgent = WebViewDoHInterceptor.sanitizeUserAgent(settings.userAgentString)
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                // useWideViewPort must remain true so mobile pages honor <meta name="viewport">
                useWideViewPort = true
                loadWithOverviewMode = true
                layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = true
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = !prefs.blockPopups
                userAgentString = if (desktopMode) DESKTOP_USER_AGENT else defaultMobileUserAgent
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    isAlgorithmicDarkeningAllowed = prefs.darkWebPages
                }
            }
            setInitialScale(0)
            val wv = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            addJavascriptInterface(
                JsMediaBridge(tabId, this),
                "ZeeBrowserBridge"
            )

            webViewClient = createWebViewClient(tabId)
            webChromeClient = createWebChromeClient(tabId)

            setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                val currentPage = this.url ?: ""
                val mediaType = MediaSnifferEngine.classifyMediaUrl(url, mimeType, contentLength)
                    ?: MediaType.FILE
                val media = DetectedMedia(
                    url = url,
                    pageUrl = currentPage,
                    title = guessedName,
                    mimeType = mimeType,
                    mediaType = mediaType,
                    contentLength = contentLength,
                    cookies = cookies,
                    referer = currentPage.ifBlank { null },
                    userAgent = userAgent,
                    origin = UrlUtils.extractHost(currentPage)?.let { "https://$it" }
                )
                mainHandler.post { onDirectDownloadRequested(media) }
            }
        }

        webViews[tabId] = webView
        return webView
    }

    fun getExistingWebView(tabId: String): WebView? = webViews[tabId]

    fun getTabPreview(tabId: String): Bitmap? = tabPreviews[tabId]?.takeIf { !it.isRecycled }

    fun captureTabPreview(tabId: String): Bitmap? {
        val wv = webViews[tabId] ?: return tabPreviews[tabId]
        if (wv.width <= 0 || wv.height <= 0) return tabPreviews[tabId]
        return runCatching {
            val bmp = Bitmap.createBitmap(PREVIEW_WIDTH, PREVIEW_HEIGHT, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            val scale = PREVIEW_WIDTH.toFloat() / wv.width.toFloat()
            canvas.scale(scale, scale)
            wv.draw(canvas)
            val old = tabPreviews.put(tabId, bmp)
            if (old != null && old !== bmp && !old.isRecycled) {
                old.recycle()
            }
            bmp
        }.getOrNull() ?: tabPreviews[tabId]
    }

    fun loadUrl(tabId: String, url: String, desktopMode: Boolean, allowRedirectOnce: Boolean = false) {
        if (url == "about:home") {
            tabUrls.remove(tabId)
            return
        }
        val cleanUrl = if (prefs.cleanLinksEnabled) UrlUtils.stripTrackingParams(url).first else url
        if (allowRedirectOnce) {
            allowedRedirectBypass[tabId] = cleanUrl
        }
        tabUrls[tabId] = cleanUrl
        val wv = getOrCreateWebView(tabId, desktopMode)
        applySiteRuleToWebView(wv, UrlUtils.extractHost(cleanUrl), tabId)
        val extraHeaders = buildMap {
            if (prefs.doNotTrack) put("DNT", "1")
            if (prefs.ghostModeEnabled) put("Referer", DECOY_REFERER)
        }
        if (extraHeaders.isNotEmpty()) {
            wv.loadUrl(cleanUrl, extraHeaders)
        } else {
            wv.loadUrl(cleanUrl)
        }
    }

    fun launchExternalUri(uriString: String) {
        runCatching {
            val uri = Uri.parse(uriString)
            val intent = if (uri.scheme.equals("intent", ignoreCase = true)) {
                Intent.parseUri(uriString, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun fillCredentials(tabId: String, username: String, password: String) {
        webViews[tabId]?.evaluateJavascript(PrivacyScripts.buildPasswordFillJs(username, password), null)
    }

    fun applySiteRuleToWebView(webView: WebView, host: String?, tabId: String? = null) {
        val rule = host?.let { getSiteRule(it) }
        val bypassActive = tabId != null && getTabBypassLevel(tabId) != BypassLevel.NORMAL
        CookieManager.getInstance().setAcceptThirdPartyCookies(
            webView,
            if (bypassActive) true else !(rule?.blockThirdPartyCookies ?: false)
        )
        webView.settings.mediaPlaybackRequiresUserGesture = if (bypassActive) false else (rule?.muteAutoplay ?: false)
    }

    fun applyDesktopMode(webView: WebView, desktopMode: Boolean) {
        val targetUa = if (desktopMode) DESKTOP_USER_AGENT else (defaultMobileUserAgent ?: return)
        val settings = webView.settings
        val needsUpdate = settings.userAgentString != targetUa ||
            !settings.useWideViewPort ||
            !settings.loadWithOverviewMode
        if (needsUpdate) {
            settings.userAgentString = targetUa
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
            webView.setInitialScale(0)
            webView.requestLayout()
        }
    }

    fun applyDarkWebPagesToAll(enabled: Boolean) {
        webViews.values.forEach { wv ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                wv.settings.isAlgorithmicDarkeningAllowed = enabled
            }
            if (enabled) {
                wv.evaluateJavascript(MediaSnifferEngine.DARK_MODE_CSS_JS, null)
            }
        }
    }

    fun applyPopupSettingToAll(blockPopups: Boolean) {
        webViews.values.forEach { wv ->
            wv.settings.javaScriptCanOpenWindowsAutomatically = !blockPopups
        }
    }

    fun getBackHistoryEntries(tabId: String): List<Pair<Int, String>> {
        val wv = webViews[tabId] ?: return emptyList()
        val list = wv.copyBackForwardList()
        val cur = list.currentIndex
        val out = mutableListOf<Pair<Int, String>>()
        for (i in (cur - 1) downTo maxOf(0, cur - 10)) {
            val item = list.getItemAtIndex(i)
            val title = item.title?.ifBlank { item.url } ?: item.url
            out += (i - cur) to title
        }
        return out
    }

    fun goBackOrForward(tabId: String, steps: Int) {
        val wv = webViews[tabId] ?: return
        if (wv.canGoBackOrForward(steps)) {
            wv.goBackOrForward(steps)
        }
    }

    fun triggerReaderMode(tabId: String) {
        webViews[tabId]?.evaluateJavascript(PrivacyScripts.READER_EXTRACT_JS, null)
    }

    fun activateElementZapper(tabId: String) {
        webViews[tabId]?.evaluateJavascript(PrivacyScripts.ELEMENT_ZAPPER_ACTIVATE_JS, null)
    }

    fun deactivateElementZapper(tabId: String) {
        webViews[tabId]?.evaluateJavascript(PrivacyScripts.ELEMENT_ZAPPER_DEACTIVATE_JS, null)
    }

    fun exportCurrentPageToPdf(tabId: String, activityContext: Context) {
        val wv = webViews[tabId] ?: return
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val title = UrlUtils.sanitizeFileName(wv.title ?: "ZeeBrowser_Page", "page")
        val adapter = wv.createPrintDocumentAdapter(title)
        printManager.print(title, adapter, PrintAttributes.Builder().build())
    }

    fun shredCookiesForHosts(hosts: List<String>) {
        if (hosts.isEmpty()) return
        val cm = CookieManager.getInstance()
        for (h in hosts) {
            listOf("https://$h", "http://$h", "https://www.$h").forEach { origin ->
                val hostCookies = cm.getCookie(origin) ?: ""
                hostCookies.split(';').forEach { pair ->
                    val name = pair.substringBefore('=').trim()
                    if (name.isNotEmpty()) {
                        cm.setCookie(origin, "$name=; Max-Age=0; path=/")
                    }
                }
            }
        }
        cm.flush()
    }

    fun destroyTabKeepPreview(tabId: String) {
        captureTabPreview(tabId)
        tabUrls.remove(tabId)
        pendingAdCounts.remove(tabId)
        lastAdFlushTime.remove(tabId)
        val wv = webViews.remove(tabId) ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.removeAllViews()
        wv.destroy()
    }

    fun destroyTab(tabId: String) {
        tabUrls.remove(tabId)
        pendingAdCounts.remove(tabId)
        lastAdFlushTime.remove(tabId)
        allowedRedirectBypass.remove(tabId)
        tabPreviews.remove(tabId)?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        val wv = webViews.remove(tabId) ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.clearHistory()
        wv.removeAllViews()
        wv.destroy()
    }

    fun destroyAllAndPauseTimers() {
        val keys = webViews.keys.toList()
        for (id in keys) {
            destroyTab(id)
        }
        val first = WebView(context)
        first.pauseTimers()
        first.destroy()
    }

    fun pauseTimers() {
        webViews.values.firstOrNull()?.pauseTimers()
    }

    fun resumeTimers() {
        webViews.values.firstOrNull()?.resumeTimers()
    }

    private fun recordAdBlocked(tabId: String) {
        val counter = pendingAdCounts.getOrPut(tabId) { AtomicInteger(0) }
        val current = counter.incrementAndGet()
        val lastFlush = lastAdFlushTime.getOrPut(tabId) { AtomicLong(0L) }
        val now = System.currentTimeMillis()
        val prev = lastFlush.get()
        if (current >= 1 && now - prev >= 300L && lastFlush.compareAndSet(prev, now)) {
            val delta = counter.getAndSet(0)
            if (delta > 0) {
                mainHandler.post { onAdsBlockedBatch(tabId, delta) }
            }
        }
    }

    private fun flushAdBlocks(tabId: String) {
        val delta = pendingAdCounts[tabId]?.getAndSet(0) ?: 0
        if (delta > 0) {
            mainHandler.post { onAdsBlockedBatch(tabId, delta) }
        }
    }

    private fun extractFallbackUrlFromIntent(intentUri: String): String? {
        return runCatching {
            val parsed = Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME)
            parsed.getStringExtra("browser_fallback_url")
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        }.getOrNull()
    }

    private fun createWebViewClient(tabId: String): WebViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val req = request ?: return null
            val reqUrl = req.url?.toString() ?: return null
            val pageUrl = tabUrls[tabId]
            val pageHost = UrlUtils.extractHost(pageUrl)
            val rule = pageHost?.let { getSiteRule(it) }

            val bypassLevel = getTabBypassLevel(tabId)
            val adMode = when {
                prefs.ghostModeEnabled -> SiteAdBlockMode.STRICT
                else -> rule?.adBlockMode ?: SiteAdBlockMode.DEFAULT
            }
            val blockAllowed = bypassLevel == BypassLevel.NORMAL &&
                prefs.adBlockEnabled &&
                adMode != SiteAdBlockMode.WHITELIST
            if (blockAllowed && AdBlockerEngine.shouldBlock(reqUrl, pageHost, strict = adMode == SiteAdBlockMode.STRICT)) {
                recordAdBlocked(tabId)
                return AdBlockerEngine.emptyResponse()
            }

            val mediaType = MediaSnifferEngine.classifyMediaUrl(reqUrl)
            if (mediaType != null) {
                val headers = req.requestHeaders ?: emptyMap()
                val referer = headers["Referer"] ?: headers["referer"] ?: pageUrl
                val ua = headers["User-Agent"] ?: headers["user-agent"]
                val origin = headers["Origin"] ?: headers["origin"]
                val detected = DetectedMedia(
                    url = reqUrl,
                    pageUrl = pageUrl ?: "",
                    title = UrlUtils.sanitizeFileName(
                        reqUrl.substringBefore('?').substringAfterLast('/', "video"),
                        "stream"
                    ),
                    mediaType = mediaType,
                    cookies = null,
                    referer = referer,
                    userAgent = ua,
                    origin = origin,
                    resolution = MediaSnifferEngine.extractResolutionFromUrl(reqUrl)
                )
                mainHandler.post { onMediaDetected(tabId, detected) }
            }

            if (bypassLevel.level >= 2 || prefs.dnsProvider != DnsProvider.SYSTEM) {
                dohInterceptor.interceptGetRequest(req)?.let { return it }
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return false
            val rawUrl = uri.toString()
            val scheme = uri.scheme?.lowercase() ?: return false
            val currentPage = tabUrls[tabId]
            val currentHost = UrlUtils.extractHost(currentPage)

            if (scheme == "http" || scheme == "https") {
                if (prefs.redirectGuardEnabled && request.isForMainFrame) {
                    val bypassed = allowedRedirectBypass.remove(tabId)
                    val targetHost = UrlUtils.extractHost(rawUrl)
                    if (bypassed != rawUrl &&
                        currentHost != null &&
                        targetHost != null &&
                        targetHost != currentHost &&
                        AdBlockerEngine.isKnownAdOrRedirectHost(rawUrl)
                    ) {
                        mainHandler.post { onRedirectBlocked(tabId, rawUrl) }
                        DiagnosticLogger.log(
                            DiagnosticLogger.Severity.INFO,
                            "SHIELD_REDIRECT",
                            "Blocked cross-domain ad redirect",
                            mapOf("fromHost" to (currentHost ?: ""), "targetHost" to targetHost)
                        )
                        return true
                    }
                }
                if (prefs.cleanLinksEnabled && request.isForMainFrame) {
                    val (cleaned, removed) = UrlUtils.stripTrackingParams(rawUrl)
                    if (removed > 0 && cleaned != rawUrl) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                }
                return false
            }

            // Universal Stay-in-Browser Gatekeeper for ANY non-HTTP scheme (intent://, reddit://, tiktok://, market://, etc.)
            if (prefs.stayInBrowserEnabled && (currentHost == null || !prefs.allowedAppLaunchHosts.contains(currentHost))) {
                if (scheme == "intent") {
                    val fallback = extractFallbackUrlFromIntent(rawUrl)
                    if (fallback != null) {
                        view?.loadUrl(fallback)
                        return true
                    }
                }
                mainHandler.post {
                    onExternalAppLaunchBlocked(
                        PendingAppLaunch(
                            tabId = tabId,
                            host = currentHost ?: "this site",
                            targetUri = rawUrl,
                            fallbackUrl = if (scheme == "intent") extractFallbackUrlFromIntent(rawUrl) else null
                        )
                    )
                }
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.INFO,
                    "SHIELD_APP_LAUNCH",
                    "Blocked external app launch attempt",
                    mapOf("host" to (currentHost ?: ""), "scheme" to scheme)
                )
                return true
            }

            launchExternalUri(rawUrl)
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            if (isReload || url.isNullOrBlank()) return
            val prevBase = tabUrls[tabId]?.substringBefore('#')
            val newBase = url.substringBefore('#')
            if (prevBase != newBase) {
                tabUrls[tabId] = url
                pendingAdCounts[tabId]?.set(0)
                onNavigationStarted(tabId, url)
                if (view != null) {
                    onTabUpdated(
                        tabId,
                        url,
                        view.title,
                        null,
                        null,
                        view.canGoBack(),
                        view.canGoForward()
                    )
                }
            }
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (!url.isNullOrBlank()) {
                val prevBase = tabUrls[tabId]?.substringBefore('#')
                val newBase = url.substringBefore('#')
                tabUrls[tabId] = url
                if (view != null) {
                    applySiteRuleToWebView(view, UrlUtils.extractHost(url), tabId)
                }
                if (prevBase != null && prevBase != newBase) {
                    pendingAdCounts[tabId]?.set(0)
                    onNavigationStarted(tabId, url)
                }
            }
            if (view != null) {
                onTabUpdated(
                    tabId,
                    url,
                    view.title,
                    true,
                    15,
                    view.canGoBack(),
                    view.canGoForward()
                )
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                val desc = error?.description?.toString()?.ifBlank { "Connection failed" } ?: "Connection failed"
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.ERROR,
                    "NETWORK",
                    desc,
                    mapOf(
                        "url" to (request.url?.toString() ?: ""),
                        "errorCode" to (error?.errorCode ?: -1),
                        "bypassLevel" to getTabBypassLevel(tabId).shortLabel
                    )
                )
                mainHandler.post { onLoadError(tabId, desc) }
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.ANOMALY,
                    "HTTP_ERROR",
                    "HTTP ${errorResponse?.statusCode} on main frame",
                    mapOf(
                        "url" to (request.url?.toString() ?: ""),
                        "status" to (errorResponse?.statusCode ?: 0),
                        "bypassLevel" to getTabBypassLevel(tabId).shortLabel
                    )
                )
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            val wv = view ?: return
            val finalUrl = url ?: wv.url ?: ""
            if (finalUrl.isNotBlank()) tabUrls[tabId] = finalUrl
            val finalTitle = wv.title?.ifBlank { finalUrl } ?: finalUrl

            flushAdBlocks(tabId)
            onTabUpdated(
                tabId,
                finalUrl,
                finalTitle,
                false,
                100,
                wv.canGoBack(),
                wv.canGoForward()
            )
            if (finalUrl.startsWith("http://") || finalUrl.startsWith("https://")) {
                onPageCommitted(tabId, finalUrl, finalTitle)
                val bypassLevel = getTabBypassLevel(tabId)
                val isDesktop = wv.settings.userAgentString == DESKTOP_USER_AGENT
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.INFO,
                    "PAGE_LOADED",
                    "Finished loading page",
                    mapOf(
                        "host" to (UrlUtils.extractHost(finalUrl) ?: ""),
                        "bypassLevel" to bypassLevel.shortLabel,
                        "uaMode" to if (isDesktop) "DESKTOP" else "MOBILE",
                        "wideViewport" to wv.settings.useWideViewPort
                    )
                )
                if (isDesktop) {
                    wv.evaluateJavascript(PrivacyScripts.DESKTOP_VIEWPORT_JS, null)
                }
                if (prefs.antiFingerprintEnabled && bypassLevel == BypassLevel.NORMAL) {
                    wv.evaluateJavascript(PrivacyScripts.ANTI_FINGERPRINT_JS, null)
                }
                if (prefs.backgroundAudioEnabled) {
                    wv.evaluateJavascript(PrivacyScripts.BACKGROUND_AUDIO_JS, null)
                }
                if (prefs.videoGesturesEnabled) {
                    wv.evaluateJavascript(PrivacyScripts.VIDEO_GESTURES_JS, null)
                }
                if (prefs.stayInBrowserEnabled && bypassLevel.level <= 1) {
                    wv.evaluateJavascript(PrivacyScripts.ANTI_APP_NAG_JS, null)
                }
                if (prefs.ghostModeEnabled) {
                    wv.evaluateJavascript(PrivacyScripts.GHOST_DECOY_REFERER_JS, null)
                }
                if (prefs.autoDetectAdultVault) {
                    wv.evaluateJavascript(PrivacyScripts.ADULT_META_CHECK_JS, null)
                }
                if (prefs.passwordAutoSaveOffer) {
                    wv.evaluateJavascript(PrivacyScripts.PASSWORD_CAPTURE_JS, null)
                }
                wv.evaluateJavascript(MediaSnifferEngine.INJECTED_MEDIA_SNIFFER_JS, null)
                if (prefs.darkWebPages) {
                    wv.evaluateJavascript(MediaSnifferEngine.DARK_MODE_CSS_JS, null)
                }
                UrlUtils.extractHost(finalUrl)?.let { host ->
                    val zapped = getZappedSelectors(host)
                    if (zapped.isNotEmpty()) {
                        wv.evaluateJavascript(PrivacyScripts.buildZappedCssInjectionJs(zapped), null)
                    }
                }
                val matchingScripts = getScripts().filter {
                    it.enabled && UserScriptMatcher.matchesUrl(it.matchPattern, finalUrl)
                }
                for (script in matchingScripts) {
                    wv.evaluateJavascript(UserScriptMatcher.wrapScriptForInjection(script), null)
                }
            }
        }
    }

    private fun createWebChromeClient(tabId: String): WebChromeClient = object : WebChromeClient() {
        override fun getDefaultVideoPoster(): Bitmap {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            val msg = consoleMessage ?: return super.onConsoleMessage(consoleMessage)
            if (msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR ||
                msg.messageLevel() == ConsoleMessage.MessageLevel.WARNING
            ) {
                DiagnosticLogger.log(
                    DiagnosticLogger.Severity.ANOMALY,
                    "JS_CONSOLE",
                    msg.message().take(240),
                    mapOf(
                        "level" to msg.messageLevel().name,
                        "source" to msg.sourceId().take(120),
                        "line" to msg.lineNumber()
                    )
                )
            }
            return super.onConsoleMessage(consoleMessage)
        }

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            val wv = view ?: return
            onTabUpdated(
                tabId,
                wv.url,
                wv.title,
                newProgress < 100,
                newProgress,
                wv.canGoBack(),
                wv.canGoForward()
            )
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            val wv = view ?: return
            onTabUpdated(
                tabId,
                wv.url,
                title,
                null,
                null,
                wv.canGoBack(),
                wv.canGoForward()
            )
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view != null && callback != null) {
                onEnterFullscreen(view, callback)
            }
        }

        override fun onHideCustomView() {
            onExitFullscreen()
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            if (filePathCallback == null) return false
            val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            onShowFileChooser(filePathCallback, intent)
            return true
        }
    }

    private inner class JsMediaBridge(
        private val tabId: String,
        private val webView: WebView
    ) {
        @JavascriptInterface
        fun onMediaFound(url: String?, mime: String?, pageTitle: String?) {
            onRichMediaFound(url, mime, pageTitle, "", -1.0, false, false)
        }

        @JavascriptInterface
        fun onRichMediaFound(
            url: String?,
            mime: String?,
            title: String?,
            posterUrl: String?,
            durationSec: Double,
            isPlaying: Boolean,
            isVisible: Boolean
        ) {
            if (url.isNullOrBlank()) return
            val mediaType = MediaSnifferEngine.classifyMediaUrl(url, mime) ?: return
            mainHandler.post {
                val pageUrl = webView.url ?: ""
                val ua = webView.settings.userAgentString
                val cleanTitle = title?.trim()?.takeIf { it.isNotBlank() }
                    ?: UrlUtils.sanitizeFileName(url.substringBefore('?').substringAfterLast('/', "video"), "video")
                val detected = DetectedMedia(
                    url = url,
                    pageUrl = pageUrl,
                    title = cleanTitle,
                    mimeType = mime?.takeIf { it.isNotBlank() },
                    mediaType = mediaType,
                    cookies = null,
                    referer = pageUrl.ifBlank { null },
                    userAgent = ua,
                    origin = UrlUtils.extractHost(pageUrl)?.let { "https://$it" },
                    thumbnailUrl = posterUrl?.takeIf { it.startsWith("http", true) },
                    durationSec = durationSec,
                    resolution = MediaSnifferEngine.extractResolutionFromUrl(url),
                    isPlaying = isPlaying,
                    isVisible = isVisible
                )
                onMediaDetected(tabId, detected)
            }
        }

        @JavascriptInterface
        fun onReaderArticle(jsonPayload: String?) {
            if (jsonPayload.isNullOrBlank()) return
            runCatching {
                val obj = JSONObject(jsonPayload)
                val title = obj.optString("title", "Article")
                val byline = obj.optString("byline", "")
                val url = obj.optString("url", "")
                val readTime = obj.optInt("readTimeMinutes", 1)
                val arr = obj.optJSONArray("paragraphs")
                val paras = mutableListOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i, "").trim()
                        if (p.isNotEmpty()) paras += p
                    }
                }
                val article = ReaderArticle(
                    title = title,
                    byline = byline,
                    paragraphs = paras,
                    url = url,
                    readTimeMinutes = readTime
                )
                mainHandler.post { onReaderArticleReady(article) }
            }
        }

        @JavascriptInterface
        fun onElementZapped(host: String?, selector: String?) {
            val h = host?.trim()?.lowercase()?.removePrefix("www.") ?: return
            val s = selector?.trim() ?: return
            if (h.isNotEmpty() && s.isNotEmpty()) {
                mainHandler.post { onElementZapped(h, s) }
            }
        }

        @JavascriptInterface
        fun onMetaRatingDetected(rating: String?) {
            if (AdultSiteDetector.isAdultMetaHtml(rating)) {
                mainHandler.post { onAdultMetaDetected(tabId) }
            }
        }

        @JavascriptInterface
        fun onLoginSubmitted(host: String?, url: String?, username: String?, password: String?) {
            val h = host?.trim()?.lowercase() ?: return
            val p = password ?: return
            if (h.isNotEmpty() && p.isNotEmpty()) {
                mainHandler.post {
                    onLoginSubmitted(h, url.orEmpty(), username.orEmpty(), p)
                }
            }
        }
    }
}
