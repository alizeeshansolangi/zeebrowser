package com.zeebrowser.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.zeebrowser.app.browser.TabWebViewManager
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.BookmarkItem
import com.zeebrowser.app.data.BrowserTab
import com.zeebrowser.app.data.BurnMode
import com.zeebrowser.app.data.BypassLevel
import com.zeebrowser.app.data.HistoryItem
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.SavedLogin
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeAmber
import com.zeebrowser.app.ui.theme.ZeeEmerald
import com.zeebrowser.app.ui.theme.ZeeRose

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(controller: BrowserController) {
    val context = LocalContext.current
    val pal = LocalZeePalette.current

    val tabs by controller.tabs.collectAsState()
    val activeTabId by controller.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val bookmarks by controller.bookmarks.collectAsState()
    val history by controller.history.collectAsState()
    val activeDownloadsCount by controller.orchestrator.activeCount.collectAsState()
    val adBlockEnabled by controller.adBlockEnabled.collectAsState()
    val findVisible by controller.findInPageVisible.collectAsState()
    val bottomAddressBar by controller.bottomAddressBar.collectAsState()
    val barsVisible by controller.barsVisible.collectAsState()
    val zapperActive by controller.zapperModeActive.collectAsState()
    val ghostMode by controller.ghostModeEnabled.collectAsState()
    val pendingAppLaunch by controller.pendingAppLaunch.collectAsState()
    val pendingSaveLogin by controller.pendingSaveLogin.collectAsState()
    val savedLogins by controller.savedLogins.collectAsState()
    val burnMode by controller.burnMode.collectAsState()
    val showBurnConfirm by controller.showBurnConfirm.collectAsState()

    var omniboxOpen by remember(activeTab.id) { mutableStateOf(false) }
    var omniboxQuery by remember(activeTab.id, activeTab.url) {
        mutableStateOf(if (activeTab.url == "about:home") "" else activeTab.url)
    }
    var findQuery by remember { mutableStateOf("") }
    var backHistoryEntries by remember { mutableStateOf<List<Pair<Int, String>>?>(null) }
    var loginPickerList by remember { mutableStateOf<List<SavedLogin>?>(null) }

    val currentHost = UrlUtils.extractHost(activeTab.url)
    val matchingLogins = remember(currentHost, savedLogins) {
        if (currentHost.isNullOrBlank()) emptyList()
        else savedLogins.filter { it.host == currentHost }
    }

    val showChrome = barsVisible || activeTab.url == "about:home" || findVisible || zapperActive

    val addressBarContent: @Composable () -> Unit = {
        SolidAddressBar(
            tab = activeTab,
            adBlockEnabled = adBlockEnabled,
            ghostMode = ghostMode,
            findVisible = findVisible,
            findQuery = findQuery,
            onFindQueryChange = {
                findQuery = it
                controller.findInPage(it)
            },
            onFindNext = { fwd -> controller.findNext(fwd) },
            onCloseFind = {
                findQuery = ""
                controller.toggleFindInPage(false)
            },
            onOpenOmnibox = {
                omniboxQuery = if (activeTab.url == "about:home") "" else activeTab.url
                omniboxOpen = true
            },
            onOpenShield = {
                if (activeTab.url != "about:home") controller.openSheet(ActiveSheet.SITE_SHIELD)
                else controller.openSheet(ActiveSheet.MENU)
            },
            onEscalateLevel = { controller.escalateBypassLevel() },
            onBurnTap = { controller.requestBurnConfirm() },
            onBurnLongPress = { controller.handleBurnLongPress() },
            onReloadOrStop = { controller.reloadOrStop() },
            onSwipeTab = { delta -> controller.switchAdjacentTab(delta) }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pal.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Optional Element Zapper banner
            if (zapperActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ZeeRose)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Zap Mode: Tap any banner/element to hide it",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black,
                        modifier = Modifier.clickable { controller.stopElementZapper() }
                    ) {
                        Text(
                            text = "Done",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Top Address Bar
            if (!bottomAddressBar) {
                AnimatedVisibility(visible = showChrome) {
                    addressBarContent()
                }
            }

            // Contextual Banners: Load Error Escalation / Redirect Guard / Save Password
            if (activeTab.loadError != null && activeTab.url != "about:home") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ZeeAmber)
                        .clickable { controller.escalateBypassLevel() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Failed to load (${activeTab.loadError}). Tap to try ${activeTab.bypassLevel.next().shortLabel} Fix →",
                        color = Color(0xFF241502),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            activeTab.pendingRedirectUrl?.let { blockedUrl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.cardElevated)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Redirect blocked: ${UrlUtils.extractHost(blockedUrl) ?: blockedUrl}",
                        color = pal.textPrimary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { controller.allowPendingRedirect() }) {
                        Text("Allow", fontSize = 12.sp, color = pal.primary)
                    }
                    IconButton(onClick = { controller.dismissPendingRedirect() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = pal.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            pendingSaveLogin?.let { saveReq ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.cardElevated)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = ZeeEmerald, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Save encrypted login for ${saveReq.host}?",
                        color = pal.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { controller.savePendingLogin() }) {
                        Text("Save", fontSize = 12.sp, color = ZeeEmerald, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { controller.dismissPendingLogin() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = pal.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Main Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeTab.url == "about:home") {
                    MinimalSolidHome(
                        tab = activeTab,
                        adBlockEnabled = adBlockEnabled,
                        ghostMode = ghostMode,
                        onOpenOmnibox = {
                            omniboxQuery = ""
                            omniboxOpen = true
                        },
                        onOpenDownloads = { controller.openRoute(BrowserScreenRoute.DOWNLOADS) },
                        onOpenBookmarks = { controller.openRoute(BrowserScreenRoute.BOOKMARKS) },
                        onOpenUserScripts = { controller.openRoute(BrowserScreenRoute.USERSCRIPTS) },
                        onNewIncognito = { controller.openUrlInNewTab("about:home", incognito = true) },
                        onOpenSettings = { controller.openRoute(BrowserScreenRoute.SETTINGS) },
                        onBurnTap = { controller.requestBurnConfirm() },
                        onBurnLongPress = { controller.handleBurnLongPress() }
                    )
                } else {
                    key(activeTab.id) {
                        WebViewHost(
                            tabId = activeTab.id,
                            desktopMode = activeTab.isDesktopMode,
                            manager = controller.webViewManager
                        )
                    }
                }

                // Bottom-start Auto-Fill Login pill when saved credentials match this host
                if (activeTab.url != "about:home" && matchingLogins.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = pal.cardElevated,
                        border = BorderStroke(1.dp, pal.primary),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, bottom = 14.dp)
                            .clickable {
                                if (matchingLogins.size == 1) {
                                    controller.fillSavedLoginWithBiometric(matchingLogins.first())
                                } else {
                                    loginPickerList = matchingLogins
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = pal.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Fill Login", color = pal.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Bottom-end Floating Media Grabber Pill
                val showMediaPill = activeTab.url != "about:home" &&
                    activeTab.detectedMedia.isNotEmpty() &&
                    !activeTab.pillDismissed

                val hasPlaying = activeTab.detectedMedia.any { it.isPlaying }
                val hasVideo = activeTab.detectedMedia.any {
                    it.mediaType == MediaType.VIDEO_HLS ||
                        it.mediaType == MediaType.VIDEO_DIRECT ||
                        it.mediaType == MediaType.VIDEO_DASH
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showMediaPill,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 14.dp)
                ) {
                    FloatingMediaPill(
                        count = activeTab.detectedMedia.size,
                        hasPlaying = hasPlaying,
                        hasVideo = hasVideo,
                        onClick = { controller.openSheet(ActiveSheet.MEDIA_GRABBER) },
                        onDismiss = { controller.dismissMediaPill() }
                    )
                }
            }

            // Bottom Address Bar
            if (bottomAddressBar) {
                AnimatedVisibility(visible = showChrome) {
                    addressBarContent()
                }
            }

            // Solid Bottom Navigation Dock
            AnimatedVisibility(visible = showChrome) {
                Surface(
                    color = pal.surface,
                    border = BorderStroke(1.dp, pal.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = activeTab.url != "about:home",
                                    onClick = { controller.goBack() },
                                    onLongClick = {
                                        val entries = controller.getBackHistoryEntries()
                                        if (entries.isNotEmpty()) backHistoryEntries = entries
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = if (activeTab.url != "about:home") pal.textPrimary
                                else pal.textSecondary.copy(alpha = 0.35f)
                            )
                        }

                        IconButton(
                            onClick = { controller.goForward() },
                            enabled = activeTab.canGoForward
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (activeTab.canGoForward) pal.textPrimary
                                else pal.textSecondary.copy(alpha = 0.35f)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (activeTab.isIncognito) pal.incognito else pal.primary)
                                .clickable { controller.navigate("about:home", activeTab.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Home,
                                contentDescription = "Home",
                                tint = if (activeTab.isIncognito) Color.White else pal.onPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { controller.openTabGallery() },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        1.8.dp,
                                        if (activeTab.isIncognito) pal.incognito else pal.textPrimary,
                                        RoundedCornerShape(6.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tabs.size.toString(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (activeTab.isIncognito) pal.incognito else pal.textPrimary
                                )
                            }
                        }

                        IconButton(onClick = { controller.openRoute(BrowserScreenRoute.DOWNLOADS) }) {
                            BadgedBox(
                                badge = {
                                    if (activeDownloadsCount > 0) {
                                        Badge(containerColor = pal.primary) {
                                            Text(
                                                text = activeDownloadsCount.toString(),
                                                color = pal.onPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = "Downloads",
                                    tint = pal.textPrimary
                                )
                            }
                        }

                        IconButton(onClick = { controller.openSheet(ActiveSheet.MENU) }) {
                            Icon(
                                Icons.Rounded.MoreHoriz,
                                contentDescription = "Menu",
                                tint = pal.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // Universal Stay-in-Browser External App Launch Dialog
        pendingAppLaunch?.let { req ->
            AlertDialog(
                onDismissRequest = { controller.stayInBrowserFromPrompt() },
                containerColor = pal.surface,
                title = { Text("Blocked External App Launch", color = pal.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${req.host} tried to open an installed app:",
                            color = pal.textSecondary,
                            fontSize = 13.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = pal.card,
                            border = BorderStroke(1.dp, pal.border)
                        ) {
                            Text(
                                text = req.targetUri,
                                color = pal.primary,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { controller.stayInBrowserFromPrompt() },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary)
                    ) {
                        Text("Stay in Browser")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { controller.allowExternalLaunchOnce() }) {
                            Text("Open Once")
                        }
                        TextButton(onClick = { controller.alwaysAllowExternalHost() }) {
                            Text("Always Allow")
                        }
                    }
                }
            )
        }

        // Saved Login Picker Dialog (when multiple accounts exist for one site)
        loginPickerList?.let { list ->
            AlertDialog(
                onDismissRequest = { loginPickerList = null },
                containerColor = pal.surface,
                title = { Text("Choose Login", color = pal.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = pal.card,
                                border = BorderStroke(1.dp, pal.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        loginPickerList = null
                                        controller.fillSavedLoginWithBiometric(item)
                                    }
                            ) {
                                Text(
                                    text = item.username.ifBlank { "(No username)" },
                                    color = pal.textPrimary,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { loginPickerList = null }) { Text("Cancel") }
                }
            )
        }

        // Back-History Long-Press Dialog
        backHistoryEntries?.let { entries ->
            AlertDialog(
                onDismissRequest = { backHistoryEntries = null },
                containerColor = pal.surface,
                title = { Text("Tab History", color = pal.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(entries) { (steps, title) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = pal.card,
                                border = BorderStroke(1.dp, pal.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        controller.jumpHistorySteps(steps)
                                        backHistoryEntries = null
                                    }
                            ) {
                                Text(
                                    text = title,
                                    color = pal.textPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { backHistoryEntries = null }) { Text("Close") }
                }
            )
        }

        // Emergency 🔥 Burn Confirmation Dialog
        if (showBurnConfirm) {
            val isFactory = burnMode == BurnMode.FACTORY_CLEAN_SLATE
            val accent = if (isFactory) ZeeRose else ZeeAmber
            AlertDialog(
                onDismissRequest = { controller.dismissBurnConfirm() },
                containerColor = pal.surface,
                title = {
                    Text(
                        "🔥 Emergency Burn",
                        color = accent,
                        fontWeight = FontWeight.ExtraBold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pal.card,
                            border = BorderStroke(1.dp, accent)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Mode: ${burnMode.displayName}",
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = burnMode.description,
                                    color = pal.textPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Text(
                            text = if (isFactory) {
                                "Warning: Passwords, Private Vault videos, and normal downloads will be permanently erased."
                            } else {
                                "Tip: Press & hold 🔥 for instant 1-step burn without this prompt."
                            },
                            color = pal.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { controller.executeBurn(burnMode) },
                        colors = ButtonDefaults.buttonColors(containerColor = ZeeRose, contentColor = Color.White)
                    ) {
                        Text("🔥 Burn Now", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                controller.dismissBurnConfirm()
                                controller.openRoute(BrowserScreenRoute.SETTINGS)
                            }
                        ) {
                            Text("Settings")
                        }
                        TextButton(onClick = { controller.dismissBurnConfirm() }) {
                            Text("Cancel")
                        }
                    }
                }
            )
        }

        // Omnibox Overlay
        AnimatedVisibility(
            visible = omniboxOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            OmniboxOverlay(
                query = omniboxQuery,
                currentPageUrl = activeTab.url,
                bookmarks = bookmarks,
                history = history,
                onQueryChange = { omniboxQuery = it },
                onSubmit = { target ->
                    omniboxOpen = false
                    controller.navigate(target, activeTab.id)
                },
                onCopyCurrent = {
                    val clean = controller.cleanUrlForShare(activeTab.url)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("URL", clean))
                    Toast.makeText(context, "Clean link copied", Toast.LENGTH_SHORT).show()
                },
                onPasteAndGo = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val pasted = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                    if (!pasted.isNullOrBlank()) {
                        omniboxOpen = false
                        controller.navigate(pasted, activeTab.id)
                    }
                },
                onDismiss = { omniboxOpen = false }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SolidAddressBar(
    tab: BrowserTab,
    adBlockEnabled: Boolean,
    ghostMode: Boolean,
    findVisible: Boolean,
    findQuery: String,
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onCloseFind: () -> Unit,
    onOpenOmnibox: () -> Unit,
    onOpenShield: () -> Unit,
    onEscalateLevel: () -> Unit,
    onBurnTap: () -> Unit,
    onBurnLongPress: () -> Unit,
    onReloadOrStop: () -> Unit,
    onSwipeTab: (Int) -> Unit
) {
    val pal = LocalZeePalette.current
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (tab.isIncognito) Color(0xFF1A1230) else pal.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (tab.isIncognito) Color(0xFF281C47) else pal.card,
            border = BorderStroke(1.dp, if (tab.isIncognito) pal.incognito else pal.border),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .pointerInput(tab.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                        onDragEnd = {
                            if (dragAccum > 80f) onSwipeTab(-1)
                            else if (dragAccum < -80f) onSwipeTab(1)
                            dragAccum = 0f
                        }
                    )
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pal.cardElevated)
                        .clickable(onClick = onOpenShield),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            tab.isIncognito -> Icons.Rounded.VisibilityOff
                            tab.url.startsWith("https://") -> Icons.Rounded.Lock
                            else -> Icons.Rounded.Public
                        },
                        contentDescription = "Site shield",
                        tint = when {
                            tab.isIncognito -> pal.incognito
                            tab.url.startsWith("https://") -> ZeeEmerald
                            else -> pal.primary
                        },
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(Modifier.width(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenOmnibox)
                ) {
                    if (tab.url == "about:home") {
                        Text(
                            text = if (tab.isIncognito) "Search incognito or enter URL"
                            else if (ghostMode) "Ghost Mode: Search privately..."
                            else "Search or enter web address",
                            color = pal.textSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        val domain = UrlUtils.extractHost(tab.url) ?: tab.url
                        Text(
                            text = domain,
                            color = pal.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Always-reachable Emergency 🔥 Burn badge (tap = confirm, long-press = instant burn)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF33141B),
                    border = BorderStroke(1.dp, ZeeRose),
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = onBurnTap,
                            onLongClick = onBurnLongPress
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.LocalFireDepartment,
                            contentDescription = "Emergency Burn",
                            tint = ZeeRose,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // 1-Tap Bypass Escalation Level Pill (L0 -> L1 -> L2 -> L3)
                if (tab.url != "about:home") {
                    val lvlColor = when (tab.bypassLevel) {
                        BypassLevel.NORMAL -> pal.textSecondary
                        BypassLevel.LEVEL_1_COMPAT -> ZeeEmerald
                        BypassLevel.LEVEL_2_DESKTOP_DOH -> pal.primary
                        BypassLevel.LEVEL_3_PROXY_TUNNEL -> ZeeAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = pal.cardElevated,
                        border = BorderStroke(1.dp, lvlColor),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clickable(onClick = onEscalateLevel)
                    ) {
                        Text(
                            text = tab.bypassLevel.shortLabel,
                            color = lvlColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                if (adBlockEnabled && tab.url != "about:home") {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = pal.cardElevated,
                        border = BorderStroke(1.dp, pal.border),
                        modifier = Modifier.clickable(onClick = onOpenShield)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = "Blocked ads", tint = pal.primary, modifier = Modifier.size(11.dp))
                            if (tab.blockedAdCount > 0) {
                                Spacer(Modifier.width(2.dp))
                                Text(tab.blockedAdCount.toString(), color = pal.primary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (tab.url != "about:home") {
                    IconButton(onClick = onReloadOrStop, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = if (tab.isLoading) "Stop" else "Reload",
                            tint = pal.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (tab.isLoading && tab.progress in 1..99) {
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(pal.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((tab.progress / 100f).coerceIn(0.05f, 1f))
                        .fillMaxHeight()
                        .background(if (tab.isIncognito) pal.incognito else pal.primary)
                )
            }
        }

        AnimatedVisibility(visible = findVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = onFindQueryChange,
                    placeholder = { Text("Find on page...", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onFindNext(false) }) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous")
                }
                IconButton(onClick = { onFindNext(true) }) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next")
                }
                IconButton(onClick = onCloseFind) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close find")
                }
            }
        }
    }
}

@Composable
private fun WebViewHost(
    tabId: String,
    desktopMode: Boolean,
    manager: TabWebViewManager
) {
    AndroidView(
        factory = {
            manager.getOrCreateWebView(tabId, desktopMode).also { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
            }
        },
        update = { wv ->
            manager.applyDesktopMode(wv, desktopMode)
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun FloatingMediaPill(
    count: Int,
    hasPlaying: Boolean,
    hasVideo: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalZeePalette.current
    val bg = if (hasPlaying) ZeeEmerald else pal.primary
    val fg = if (hasPlaying) Color(0xFF032016) else pal.onPrimary

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        shadowElevation = 8.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clickable(onClick = onClick)
                    .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (hasPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Download,
                    contentDescription = "Detected media",
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = when {
                        hasPlaying -> "Playing • Grab ($count)"
                        hasVideo -> "Videos ($count)"
                        else -> "Files ($count)"
                    },
                    color = fg,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.5.sp
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(fg.copy(alpha = 0.28f))
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss pill", tint = fg, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun OmniboxOverlay(
    query: String,
    currentPageUrl: String,
    bookmarks: List<BookmarkItem>,
    history: List<HistoryItem>,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onCopyCurrent: () -> Unit,
    onPasteAndGo: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalZeePalette.current
    val suggestions = remember(query, bookmarks, history) {
        val q = query.trim().lowercase()
        val bmMatches = bookmarks.filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }.take(4).map { Triple(it.title, it.url, true) }

        val histMatches = history.filter { h ->
            (q.isEmpty() || h.title.lowercase().contains(q) || h.url.lowercase().contains(q)) &&
                bmMatches.none { it.second == h.url }
        }.take(6).map { Triple(it.title, it.url, false) }

        bmMatches + histMatches
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pal.bg)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                color = pal.card,
                border = BorderStroke(1.5.dp, pal.primary)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = pal.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = pal.textPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(pal.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = { if (query.isNotBlank()) onSubmit(query) }
                        ),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text("Type URL or search...", color = pal.textSecondary, fontSize = 14.sp)
                            }
                            inner()
                        }
                    )
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = pal.textPrimary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = pal.textPrimary)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (currentPageUrl != "about:home") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = pal.card,
                    border = BorderStroke(1.dp, pal.border),
                    modifier = Modifier.clickable(onClick = onCopyCurrent)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = pal.primary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Clean Link", fontSize = 12.sp, color = pal.textPrimary)
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = pal.card,
                border = BorderStroke(1.dp, pal.border),
                modifier = Modifier.clickable(onClick = onPasteAndGo)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ContentPasteGo, contentDescription = null, tint = pal.secondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste & Go", fontSize = 12.sp, color = pal.textPrimary)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(suggestions) { (title, url, isBm) ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = pal.card,
                    border = BorderStroke(1.dp, pal.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSubmit(url) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isBm) Icons.Rounded.Bookmark else Icons.Rounded.History,
                            contentDescription = null,
                            tint = if (isBm) pal.primary else pal.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, color = pal.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(url, color = pal.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinimalSolidHome(
    tab: BrowserTab,
    adBlockEnabled: Boolean,
    ghostMode: Boolean,
    onOpenOmnibox: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenUserScripts: () -> Unit,
    onNewIncognito: () -> Unit,
    onOpenSettings: () -> Unit,
    onBurnTap: () -> Unit,
    onBurnLongPress: () -> Unit
) {
    val pal = LocalZeePalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (tab.isIncognito) Color(0xFF100B1D) else pal.bg)
    ) {
        // Top-right Emergency 🔥 Burn & Settings Gear
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF33141B),
                border = BorderStroke(1.dp, ZeeRose),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = onBurnTap,
                        onLongClick = onBurnLongPress
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = "Emergency Burn",
                        tint = ZeeRose,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Burn",
                        color = ZeeRose,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = pal.textSecondary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = when {
                    tab.isIncognito -> "ZeeBrowser Private"
                    ghostMode -> "ZeeBrowser Ghost"
                    else -> "ZeeBrowser"
                },
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                color = if (tab.isIncognito) pal.incognito else if (ghostMode) ZeeEmerald else pal.primary
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = pal.card,
                border = BorderStroke(1.dp, pal.border)
            ) {
                Text(
                    text = when {
                        tab.isIncognito -> "Incognito • Recents Blur • Zero Idle Drain"
                        ghostMode -> "Ghost Mode • DuckDuckGo + Decoy Referer"
                        adBlockEnabled -> "Ad-Shield ON • Stay-in-Browser • Media Grabber"
                        else -> "Stay-in-Browser • Media Grabber • Turbo Streams"
                    },
                    fontSize = 11.sp,
                    color = pal.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(26.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = pal.card,
                border = BorderStroke(1.5.dp, if (tab.isIncognito) pal.incognito else pal.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable(onClick = onOpenOmnibox)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (tab.isIncognito) pal.incognito else pal.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Search web or enter URL...",
                        color = pal.textSecondary,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeGridButton(Icons.Rounded.Download, "Downloads", pal.primary, Modifier.weight(1f), onOpenDownloads)
                HomeGridButton(Icons.Rounded.Star, "Bookmarks", pal.secondary, Modifier.weight(1f), onOpenBookmarks)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeGridButton(Icons.Rounded.Code, "UserScripts", ZeeEmerald, Modifier.weight(1f), onOpenUserScripts)
                HomeGridButton(Icons.Rounded.VisibilityOff, "Private Tab", pal.incognito, Modifier.weight(1f), onNewIncognito)
            }
        }
    }
}

@Composable
private fun HomeGridButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = pal.card,
        border = BorderStroke(1.dp, pal.border),
        modifier = modifier
            .height(54.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                color = pal.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
