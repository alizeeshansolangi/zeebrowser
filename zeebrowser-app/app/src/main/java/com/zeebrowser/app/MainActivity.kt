package com.zeebrowser.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.zeebrowser.app.download.DownloadForegroundService
import com.zeebrowser.app.ui.ActiveSheet
import com.zeebrowser.app.ui.BookmarksScreen
import com.zeebrowser.app.ui.BrowserController
import com.zeebrowser.app.ui.BrowserMenuSheet
import com.zeebrowser.app.ui.BrowserScreen
import com.zeebrowser.app.ui.BrowserScreenRoute
import com.zeebrowser.app.ui.DownloadsScreen
import com.zeebrowser.app.ui.HistoryScreen
import com.zeebrowser.app.ui.IdmMediaBottomSheet
import com.zeebrowser.app.ui.PasswordVaultScreen
import com.zeebrowser.app.ui.PerSiteShieldSheet
import com.zeebrowser.app.ui.PrivateVideoPlayerOverlay
import com.zeebrowser.app.ui.ReaderModeOverlay
import com.zeebrowser.app.ui.SettingsScreen
import com.zeebrowser.app.ui.TabGalleryScreen
import com.zeebrowser.app.ui.UserScriptsScreen
import com.zeebrowser.app.ui.theme.ZeeBrowserTheme

class MainActivity : ComponentActivity() {

    private lateinit var controller: BrowserController
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingBackupPassphrase: String = ""

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && ::controller.isInitialized) {
                controller.onScreenOff()
            }
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val exportCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) controller.exportPasswordsCsv(uri)
    }

    private val importCsvLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) controller.importPasswordsCsv(uri)
    }

    private val exportEncryptedLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingBackupPassphrase.isNotEmpty()) {
            controller.exportEncryptedBackup(uri, pendingBackupPassphrase)
            pendingBackupPassphrase = ""
        }
    }

    private val importEncryptedLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && pendingBackupPassphrase.isNotEmpty()) {
            controller.importEncryptedBackup(uri, pendingBackupPassphrase)
            pendingBackupPassphrase = ""
        }
    }

    private val exportLogsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) controller.exportDiagnosticLogsToUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val app = application as ZeeBrowserApp
        controller = BrowserController(
            app = app,
            activityContext = this,
            onEnterFullscreen = { view, callback -> showFullscreenVideo(view, callback) },
            onExitFullscreen = { hideFullscreenVideo() },
            onShowFileChooser = { callback, intent ->
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                runCatching { fileChooserLauncher.launch(intent) }.onFailure {
                    filePathCallback?.onReceiveValue(null)
                    filePathCallback = null
                }
            },
            onRequestPip = { enterPipSafe() },
            onExitAppRequested = { finishAndRemoveTask() }
        )

        handleIncomingIntent(intent)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (fullscreenView != null) {
                        hideFullscreenVideo()
                        return
                    }
                    if (controller.playingVaultDownload.value != null) {
                        controller.closeVaultPlayer()
                        return
                    }
                    if (controller.readerArticle.value != null) {
                        controller.closeReaderMode()
                        return
                    }
                    if (controller.zapperModeActive.value) {
                        controller.stopElementZapper()
                        return
                    }
                    if (controller.sheet.value != ActiveSheet.NONE) {
                        controller.openSheet(ActiveSheet.NONE)
                        return
                    }
                    if (controller.findInPageVisible.value) {
                        controller.toggleFindInPage(false)
                        return
                    }
                    if (controller.route.value != BrowserScreenRoute.BROWSER) {
                        controller.openRoute(BrowserScreenRoute.BROWSER)
                        return
                    }
                    if (controller.goBack()) {
                        return
                    }
                    finish()
                }
            }
        )

        setContent {
            val accentTheme by controller.accentTheme.collectAsState()
            val oledBlack by controller.oledBlackEnabled.collectAsState()
            val route by controller.route.collectAsState()
            val sheet by controller.sheet.collectAsState()
            val tabs by controller.tabs.collectAsState()
            val activeTabId by controller.activeTabId.collectAsState()
            val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
            val readerArticle by controller.readerArticle.collectAsState()
            val playingVaultItem by controller.playingVaultDownload.collectAsState()
            val flagSecureEnabled by controller.flagSecureEnabled.collectAsState()
            val ghostMode by controller.ghostModeEnabled.collectAsState()

            val shouldSecureScreen = flagSecureEnabled && (
                activeTab.isIncognito ||
                    ghostMode ||
                    route == BrowserScreenRoute.PASSWORDS ||
                    playingVaultItem != null
                )

            LaunchedEffect(shouldSecureScreen) {
                if (shouldSecureScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            ZeeBrowserTheme(accentTheme = accentTheme, oledBlack = oledBlack) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when (route) {
                        BrowserScreenRoute.BROWSER -> BrowserScreen(controller)
                        BrowserScreenRoute.TABS -> TabGalleryScreen(controller) {
                            controller.openRoute(BrowserScreenRoute.BROWSER)
                        }
                        BrowserScreenRoute.DOWNLOADS -> DownloadsScreen(controller) {
                            controller.openRoute(BrowserScreenRoute.BROWSER)
                        }
                        BrowserScreenRoute.BOOKMARKS -> BookmarksScreen(controller) {
                            controller.openRoute(BrowserScreenRoute.BROWSER)
                        }
                        BrowserScreenRoute.HISTORY -> HistoryScreen(controller) {
                            controller.openRoute(BrowserScreenRoute.BROWSER)
                        }
                        BrowserScreenRoute.USERSCRIPTS -> UserScriptsScreen(controller) {
                            controller.openRoute(BrowserScreenRoute.BROWSER)
                        }
                        BrowserScreenRoute.PASSWORDS -> PasswordVaultScreen(
                            controller = controller,
                            onExportCsv = { exportCsvLauncher.launch("zeebrowser_passwords.csv") },
                            onImportCsv = { importCsvLauncher.launch(arrayOf("text/*", "text/csv")) },
                            onExportEncrypted = { pass ->
                                pendingBackupPassphrase = pass
                                exportEncryptedLauncher.launch("zeebrowser_vault.zeebackup")
                            },
                            onImportEncrypted = { pass ->
                                pendingBackupPassphrase = pass
                                importEncryptedLauncher.launch(arrayOf("*/*"))
                            },
                            onBack = { controller.openRoute(BrowserScreenRoute.BROWSER) }
                        )
                        BrowserScreenRoute.SETTINGS -> SettingsScreen(
                            controller = controller,
                            onExportLogs = { exportLogsLauncher.launch("zeebrowser_diagnostics.json") },
                            onBack = { controller.openRoute(BrowserScreenRoute.BROWSER) }
                        )
                    }

                    readerArticle?.let { article ->
                        ReaderModeOverlay(
                            article = article,
                            onExportPdf = { controller.exportPageToPdf(this@MainActivity) },
                            onClose = { controller.closeReaderMode() }
                        )
                    }

                    playingVaultItem?.let { vaultItem ->
                        PrivateVideoPlayerOverlay(
                            item = vaultItem,
                            onZeroTraceDelete = {
                                controller.orchestrator.zeroTraceDelete(vaultItem.id)
                                controller.closeVaultPlayer()
                            },
                            onClose = { controller.closeVaultPlayer() }
                        )
                    }

                    when (sheet) {
                        ActiveSheet.MENU -> BrowserMenuSheet(controller) {
                            controller.openSheet(ActiveSheet.NONE)
                        }
                        ActiveSheet.MEDIA_GRABBER -> IdmMediaBottomSheet(controller) {
                            controller.openSheet(ActiveSheet.NONE)
                        }
                        ActiveSheet.SITE_SHIELD -> PerSiteShieldSheet(controller) {
                            controller.openSheet(ActiveSheet.NONE)
                        }
                        ActiveSheet.NONE -> {}
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (fullscreenView != null) {
            enterPipSafe()
        }
    }

    override fun onResume() {
        super.onResume()
        controller.webViewManager.resumeTimers()
    }

    override fun onPause() {
        super.onPause()
        controller.closeVaultPlayer()
        controller.lockVaultIfEnabled()
        if (!controller.backgroundAudioEnabled.value && !isInPictureInPictureMode) {
            controller.webViewManager.pauseTimers()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        hideFullscreenVideo()
        controller.shutdownForZeroBatteryDrain(finishActivity = false)
        super.onDestroy()
    }

    private fun enterPipSafe() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(DownloadForegroundService.EXTRA_OPEN_DOWNLOADS, false)) {
            controller.openRoute(BrowserScreenRoute.DOWNLOADS)
            return
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val url = intent.dataString
            if (!url.isNullOrBlank()) {
                controller.openUrlInNewTab(url, incognito = false)
            }
        }
    }

    private fun showFullscreenVideo(view: View, callback: WebChromeClient.CustomViewCallback) {
        hideFullscreenVideo()
        fullscreenView = view
        fullscreenCallback = callback
        val decor = window.decorView as ViewGroup
        decor.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, decor).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun hideFullscreenVideo() {
        val view = fullscreenView ?: return
        val decor = window.decorView as ViewGroup
        decor.removeView(view)
        fullscreenCallback?.onCustomViewHidden()
        fullscreenView = null
        fullscreenCallback = null
        WindowCompat.setDecorFitsSystemWindows(window, true)
        WindowInsetsControllerCompat(window, decor).show(WindowInsetsCompat.Type.systemBars())
    }
}
