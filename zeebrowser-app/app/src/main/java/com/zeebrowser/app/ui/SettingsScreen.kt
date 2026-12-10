package com.zeebrowser.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.zeebrowser.app.browser.BrowserProxyManager
import com.zeebrowser.app.data.AccentTheme
import com.zeebrowser.app.data.BurnMode
import com.zeebrowser.app.data.DiagnosticLogger
import com.zeebrowser.app.data.DnsProvider
import com.zeebrowser.app.data.SearchEngine
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeAmber
import com.zeebrowser.app.ui.theme.ZeeEmerald
import com.zeebrowser.app.ui.theme.ZeeRose
import kotlin.math.roundToInt

private enum class SettingsCategory(val label: String) {
    ALL("All"),
    NETWORK("Network & Fix"),
    PRIVACY("Privacy"),
    VAULT("Passwords & Vault"),
    APPEARANCE("UI & Theme"),
    MEDIA("Media & Power"),
    DIAGNOSTICS("Logs & Debug")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    controller: BrowserController,
    onExportLogs: () -> Unit = {},
    onBack: () -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current

    val searchEngine by controller.searchEngine.collectAsState()
    val defaultThreads by controller.defaultThreads.collectAsState()
    val adBlock by controller.adBlockEnabled.collectAsState()
    val darkPages by controller.darkWebPages.collectAsState()
    val blockPopups by controller.blockPopups.collectAsState()
    val doNotTrack by controller.doNotTrack.collectAsState()
    val clearIncognito by controller.clearIncognitoOnExit.collectAsState()
    val cleanLinks by controller.cleanLinksEnabled.collectAsState()
    val vaultLock by controller.vaultLockEnabled.collectAsState()
    val dnsProvider by controller.dnsProvider.collectAsState()
    val antiFingerprint by controller.antiFingerprintEnabled.collectAsState()
    val bottomBar by controller.bottomAddressBar.collectAsState()
    val autoHide by controller.autoHideBars.collectAsState()
    val oledBlack by controller.oledBlackEnabled.collectAsState()
    val accentTheme by controller.accentTheme.collectAsState()
    val backgroundAudio by controller.backgroundAudioEnabled.collectAsState()
    val videoGestures by controller.videoGesturesEnabled.collectAsState()
    val hibernationMins by controller.hibernationMinutes.collectAsState()
    val wifiOnly by controller.wifiOnlyDownloads.collectAsState()
    val stayInBrowser by controller.stayInBrowserEnabled.collectAsState()
    val redirectGuard by controller.redirectGuardEnabled.collectAsState()
    val autoAdultVault by controller.autoDetectAdultVault.collectAsState()
    val flagSecure by controller.flagSecureEnabled.collectAsState()
    val wipeOnScreenOff by controller.autoWipeIncognitoOnScreenOff.collectAsState()
    val ghostMode by controller.ghostModeEnabled.collectAsState()
    val passwordSaveOffer by controller.passwordAutoSaveOffer.collectAsState()
    val proxyHostPort by controller.proxyHostPort.collectAsState()
    val proxyBypass by controller.proxyBypassHosts.collectAsState()
    val customBlockUrl by controller.customBlocklistUrl.collectAsState()
    val customBlockCount by controller.customBlocklistCount.collectAsState()
    val burnMode by controller.burnMode.collectAsState()
    val logStats by DiagnosticLogger.stats.collectAsState()

    var selectedCat by remember { mutableStateOf(SettingsCategory.ALL) }
    var proxyInput by remember(proxyHostPort) { mutableStateOf(proxyHostPort) }
    var bypassInput by remember(proxyBypass) { mutableStateOf(proxyBypass) }
    var blockUrlInput by remember(customBlockUrl) { mutableStateOf(customBlockUrl) }

    fun showCat(cat: SettingsCategory): Boolean = selectedCat == SettingsCategory.ALL || selectedCat == cat

    Scaffold(
        containerColor = pal.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = pal.surface, titleContentColor = pal.textPrimary),
                title = { Text("A-to-Z Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = pal.textPrimary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Category Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SettingsCategory.entries.forEach { cat ->
                    SolidChoiceChip(
                        label = cat.label,
                        selected = selectedCat == cat,
                        onClick = { selectedCat = cat }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showCat(SettingsCategory.NETWORK)) {
                    SectionTitle("Auto-Fix Levels & Network")
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("1-Tap Bypass Escalation (L0 → L1 → L2 → L3)", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                text = "Tap the L0 pill in the address bar whenever a page or GIF fails to load:\n• L1: Mobile + Compatibility (Ad-Shield off + App-wall hide)\n• L2: NSFW Bypass (Desktop View + Smart DoH)\n• L3: Deep Unblock (Desktop + Smart DoH + Proxy/Orbot)",
                                color = pal.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Text("Encrypted DNS (Downloads & Streams)", fontSize = 12.sp, color = pal.textSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DnsProvider.entries.forEach { provider ->
                            SolidChoiceChip(
                                label = provider.displayName,
                                selected = dnsProvider == provider,
                                onClick = { controller.setDnsProvider(provider) }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Private DNS", "one.one.one.one"))
                            Toast.makeText(context, "Copied one.one.one.one — paste in Private DNS", Toast.LENGTH_LONG).show()
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy one.one.one.one & Open Private DNS Settings", fontSize = 11.5.sp)
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Browser-Only Proxy / Orbot (Level 3)", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            OutlinedTextField(
                                value = proxyInput,
                                onValueChange = { proxyInput = it },
                                label = { Text("Proxy Host:Port (Orbot = 127.0.0.1:8118)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bypassInput,
                                onValueChange = { bypassInput = it },
                                label = { Text("Direct Bypass Hosts (comma-separated)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        controller.setProxyConfig(proxyInput, bypassInput)
                                        Toast.makeText(context, "Proxy settings saved", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Save Proxy", fontSize = 12.sp)
                                }
                                if (BrowserProxyManager.isOrbotInstalled(context)) {
                                    OutlinedButton(
                                        onClick = { BrowserProxyManager.launchOrbot(context) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Open Orbot", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (showCat(SettingsCategory.PRIVACY)) {
                    SectionTitle("Privacy & Protection")

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, if (burnMode == BurnMode.FACTORY_CLEAN_SLATE) ZeeRose else pal.border)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "🔥 Emergency Burn Button Action",
                                color = if (burnMode == BurnMode.FACTORY_CLEAN_SLATE) ZeeRose else pal.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "Choose what happens when you tap 🔥 (1-tap confirm) or hold 🔥 (instant burn):",
                                color = pal.textSecondary,
                                fontSize = 11.sp
                            )
                            BurnMode.entries.forEachIndexed { idx, mode ->
                                val selected = burnMode == mode
                                val isFactory = mode == BurnMode.FACTORY_CLEAN_SLATE
                                val activeColor = if (isFactory) ZeeRose else pal.primary
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) activeColor else pal.surface,
                                    border = BorderStroke(1.dp, if (selected) activeColor else pal.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { controller.setBurnMode(mode) }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        val selectedFg = if (isFactory) Color.White else pal.onPrimary
                                        Text(
                                            text = "${idx + 1}. ${mode.displayName}" +
                                                if (mode == BurnMode.ALL_TABS_AND_HISTORY) " (Recommended)" else "",
                                            color = if (selected) selectedFg else if (isFactory) ZeeRose else pal.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                        Text(
                                            text = mode.description,
                                            color = if (selected) selectedFg.copy(alpha = 0.88f) else pal.textSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingSwitch("Stay in Browser (Block App Launches)", "Stops reddit://, tiktok://, intent:// from kicking you to apps", stayInBrowser) {
                        controller.setStayInBrowserEnabled(it)
                    }
                    SettingSwitch("Ghost / Decoy Mode", "Routes searches via DuckDuckGo + Wikipedia Biology referer + cookie shred", ghostMode) {
                        controller.toggleGhostMode(it)
                    }
                    SettingSwitch("Redirect & Ad-Tab Hijack Guard", "Blocks spam cross-domain redirects triggered by player clicks", redirectGuard) {
                        controller.setRedirectGuardEnabled(it)
                    }
                    SettingSwitch("Ad-Shield & Scam Blocker", "Blocks ad networks, pop-unders, and adult redirect scams", adBlock) {
                        controller.setAdBlockEnabled(it)
                    }
                    SettingSwitch("Recents Blur & Screenshot Block", "Blacks out Recent Apps preview in Incognito & Vaults", flagSecure) {
                        controller.setFlagSecureEnabled(it)
                    }
                    SettingSwitch("Auto-Wipe Incognito on Screen Off", "Closes all Incognito tabs when your phone screen locks", wipeOnScreenOff) {
                        controller.setAutoWipeIncognitoOnScreenOff(it)
                    }
                    SettingSwitch("Clean Links (Strip Trackers)", "Remove utm_*, fbclid, gclid, igshid, si from URLs", cleanLinks) {
                        controller.setCleanLinksEnabled(it)
                    }
                    SettingSwitch("Anti-Fingerprinting Shield", "Mask Canvas, Battery API, and hardware metrics", antiFingerprint) {
                        controller.setAntiFingerprintEnabled(it)
                    }
                    SettingSwitch("Block Pop-up Windows", "Prevent scripts from opening unwanted pop-ups", blockPopups) {
                        controller.setBlockPopups(it)
                    }
                    SettingSwitch("Send Do-Not-Track (DNT: 1)", "Requests sites not to track browsing", doNotTrack) {
                        controller.setDoNotTrack(it)
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Custom Hosts / Blocklist URL ($customBlockCount domains)", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            OutlinedTextField(
                                value = blockUrlInput,
                                onValueChange = { blockUrlInput = it },
                                placeholder = { Text("https://small.oisd.nl/ or hosts URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { controller.fetchAndApplyCustomBlocklist(blockUrlInput) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Fetch & Apply Blocklist", fontSize = 12.sp)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { controller.clearAllowedExternalHosts() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reset 'Always Allow' External-App Sites", fontSize = 12.sp)
                    }
                }

                if (showCat(SettingsCategory.VAULT)) {
                    SectionTitle("Passwords & Secure Vault")

                    Button(
                        onClick = { controller.openRoute(BrowserScreenRoute.PASSWORDS) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Hardware-Encrypted Password Vault", fontWeight = FontWeight.Bold)
                    }

                    SettingSwitch("Offer to Save Logins", "Detect sign-in forms and save passwords in AndroidKeyStore", passwordSaveOffer) {
                        controller.setPasswordAutoSaveOffer(it)
                    }
                    SettingSwitch("Biometric Private Vault Lock", "Lock Incognito tabs & Secure Vault with fingerprint/PIN", vaultLock) {
                        controller.setVaultLockEnabled(it)
                    }
                    SettingSwitch("Auto-Detect Adult Sites → Vault", "Pre-select .nomedia Secure Vault for adult/private sites", autoAdultVault) {
                        controller.setAutoDetectAdultVault(it)
                    }
                    SettingSwitch("Zero-Drain Exit Cleanup", "Clear incognito storage & stop all WebView timers on exit", clearIncognito) {
                        controller.setClearIncognitoOnExit(it)
                    }
                }

                if (showCat(SettingsCategory.APPEARANCE)) {
                    SectionTitle("Appearance & Controls")

                    Text("Accent Color", fontSize = 12.sp, color = pal.textSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentTheme.entries.forEach { theme ->
                            SolidChoiceChip(
                                label = theme.displayName,
                                selected = accentTheme == theme,
                                onClick = { controller.setAccentTheme(theme) }
                            )
                        }
                    }

                    SettingSwitch("True OLED Pitch-Black", "Pure #000000 background to save OLED battery", oledBlack) {
                        controller.setOledBlackEnabled(it)
                    }
                    SettingSwitch("Bottom Address Bar", "Move URL pill to bottom dock for one-handed use", bottomBar) {
                        controller.setBottomAddressBar(it)
                    }
                    SettingSwitch("Auto-Hide Bars on Scroll", "Hide top & bottom chrome while scrolling down", autoHide) {
                        controller.setAutoHideBars(it)
                    }

                    Text("Search Engine", fontSize = 12.sp, color = pal.textSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SearchEngine.entries.forEach { engine ->
                            SolidChoiceChip(
                                label = engine.displayName,
                                selected = searchEngine == engine,
                                onClick = { controller.setSearchEngine(engine) }
                            )
                        }
                    }
                }

                if (showCat(SettingsCategory.MEDIA)) {
                    SectionTitle("Media, Downloads & Power")

                    SettingSwitch("Background Audio Play", "Keep web video/music playing when screen turns off", backgroundAudio) {
                        controller.setBackgroundAudioEnabled(it)
                    }
                    SettingSwitch("Video Touch Gestures", "Double-tap seek ±10s, hold for 2x speed, swipe vol/bright", videoGestures) {
                        controller.setVideoGesturesEnabled(it)
                    }
                    SettingSwitch("Dark Web Pages", "Force dark appearance on light websites", darkPages) {
                        controller.setDarkWebPages(it)
                    }
                    SettingSwitch("Wi-Fi-Only Downloads", "Pause large downloads when not on Wi-Fi", wifiOnly) {
                        controller.setWifiOnlyDownloads(it)
                    }

                    Text("Tab Hibernation (Auto-Freeze Inactive Tabs)", fontSize = 12.sp, color = pal.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Off", 10 to "10 min", 30 to "30 min").forEach { (mins, label) ->
                            SolidChoiceChip(
                                label = label,
                                selected = hibernationMins == mins,
                                onClick = { controller.setHibernationMinutes(mins) }
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Default Parallel Streams", fontWeight = FontWeight.Medium, color = pal.textPrimary)
                                Text("$defaultThreads", color = pal.primary, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = defaultThreads.toFloat(),
                                onValueChange = { controller.setDefaultThreads(it.roundToInt()) },
                                valueRange = 1f..16f,
                                steps = 14
                            )
                        }
                    }
                }

                if (showCat(SettingsCategory.DIAGNOSTICS)) {
                    SectionTitle("Diagnostic JSON Log Collector")
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Captures page modes, L0-L3 bypass switches, DoH redirects, JS console errors, HTTP anomalies, Vault/Download actions & crashes in JSON.",
                                fontSize = 11.5.sp,
                                color = pal.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(shape = RoundedCornerShape(8.dp), color = pal.surface, modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("${logStats.total}", color = pal.primary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        Text("Events", color = pal.textSecondary, fontSize = 10.5.sp)
                                    }
                                }
                                Surface(shape = RoundedCornerShape(8.dp), color = pal.surface, modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("${logStats.anomalies}", color = ZeeAmber, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        Text("Anomalies", color = pal.textSecondary, fontSize = 10.5.sp)
                                    }
                                }
                                Surface(shape = RoundedCornerShape(8.dp), color = pal.surface, modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("${logStats.errors + logStats.crashes}", color = ZeeRose, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        Text("Err/Crash", color = pal.textSecondary, fontSize = 10.5.sp)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onExportLogs,
                                    colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Save JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val json = DiagnosticLogger.exportJsonReport()
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("ZeeBrowser Diagnostics", json))
                                        Toast.makeText(context, "Diagnostic JSON copied (${logStats.total} events)", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Copy JSON", fontSize = 12.sp)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        runCatching {
                                            val file = DiagnosticLogger.writeShareableReportFile(context)
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/json"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, "ZeeBrowser Diagnostic Logs")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(share, "Share ZeeBrowser JSON Logs"))
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Share failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ZeeEmerald, contentColor = Color(0xFF032016)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Share JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        DiagnosticLogger.clear()
                                        Toast.makeText(context, "Diagnostic logs cleared", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Clear Logs", fontSize = 12.sp, color = ZeeRose)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = {
                        controller.clearBrowsingData(clearCookies = true, clearCache = true, clearHistoryToo = true)
                        Toast.makeText(context, "Cache, cookies & history cleared", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZeeRose, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Cache, Cookies & History", fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "ZeeBrowser v3.3.0 • Chromium Engine • Hardware KeyStore Vault • Zero Idle Drain",
                    fontSize = 11.sp,
                    color = pal.textSecondary
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val pal = LocalZeePalette.current
    Text(
        text = text,
        color = pal.primary,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.ExtraBold
    )
}

@Composable
private fun SolidChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) pal.primary else pal.card,
        border = BorderStroke(1.dp, if (selected) pal.primary else pal.border),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) pal.onPrimary else pal.textPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.dp, pal.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = pal.textPrimary)
                Text(subtitle, fontSize = 11.sp, color = pal.textSecondary)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
