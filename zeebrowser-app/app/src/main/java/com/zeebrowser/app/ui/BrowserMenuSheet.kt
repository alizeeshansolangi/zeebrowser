package com.zeebrowser.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ChromeReaderMode
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeAmber
import com.zeebrowser.app.ui.theme.ZeeEmerald
import com.zeebrowser.app.ui.theme.ZeeRose

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    controller: BrowserController,
    onDismiss: () -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current
    val tabs by controller.tabs.collectAsState()
    val activeTabId by controller.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val adBlockEnabled by controller.adBlockEnabled.collectAsState()
    val darkWebPages by controller.darkWebPages.collectAsState()
    val ghostMode by controller.ghostModeEnabled.collectAsState()
    val bookmarks by controller.bookmarks.collectAsState()
    val isBookmarked = bookmarks.any { it.url == activeTab.url }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = pal.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp)
        ) {
            // Active Site Control Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = pal.cardElevated,
                border = BorderStroke(1.dp, pal.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeTab.url == "about:home") "ZeeBrowser Home"
                            else (UrlUtils.extractHost(activeTab.url) ?: activeTab.url),
                            color = pal.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeTab.title.ifBlank { activeTab.url },
                            color = pal.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            controller.toggleBookmarkCurrentPage()
                            onDismiss()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Bookmark",
                            tint = if (isBookmarked) pal.primary else pal.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (activeTab.url != "about:home") {
                                val clean = controller.cleanUrlForShare(activeTab.url)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("URL", clean))
                                Toast.makeText(context, "Clean link copied", Toast.LENGTH_SHORT).show()
                            }
                            onDismiss()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = pal.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            if (activeTab.url != "about:home") {
                                val clean = controller.cleanUrlForShare(activeTab.url)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                    putExtra(Intent.EXTRA_TEXT, clean)
                                }
                                context.startActivity(Intent.createChooser(send, "Share clean link"))
                            }
                            onDismiss()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = pal.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            controller.reloadOrStop()
                            onDismiss()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = pal.textSecondary, modifier = Modifier.size(19.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 2x2 Quick Power Toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommandToggleCard(
                    icon = Icons.Rounded.Shield,
                    title = "Ad-Shield",
                    subtitle = if (adBlockEnabled) "${activeTab.blockedAdCount} blocked" else "Off",
                    active = adBlockEnabled,
                    accent = ZeeEmerald,
                    modifier = Modifier.weight(1f),
                    onClick = { controller.setAdBlockEnabled(!adBlockEnabled) }
                )
                CommandToggleCard(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "Ghost Mode",
                    subtitle = if (ghostMode) "Decoy ON" else "Normal",
                    active = ghostMode,
                    accent = ZeeEmerald,
                    modifier = Modifier.weight(1f),
                    onClick = { controller.toggleGhostMode(!ghostMode) }
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommandToggleCard(
                    icon = Icons.Rounded.DesktopWindows,
                    title = "Desktop Site",
                    subtitle = if (activeTab.isDesktopMode) "Active" else "Mobile",
                    active = activeTab.isDesktopMode,
                    accent = pal.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { controller.toggleDesktopMode() }
                )
                CommandToggleCard(
                    icon = Icons.Rounded.DarkMode,
                    title = "Dark Web",
                    subtitle = if (darkWebPages) "Active" else "Standard",
                    active = darkWebPages,
                    accent = pal.secondary,
                    modifier = Modifier.weight(1f),
                    onClick = { controller.setDarkWebPages(!darkWebPages) }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Navigation & Power Tools Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuTile(Icons.Rounded.Movie, "Media (${activeTab.detectedMedia.size})", Modifier.weight(1f)) {
                    controller.openSheet(ActiveSheet.MEDIA_GRABBER)
                }
                MenuTile(Icons.Rounded.Download, "Downloads", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.DOWNLOADS)
                }
                MenuTile(Icons.Rounded.Key, "Passwords", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.PASSWORDS)
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuTile(Icons.Rounded.Star, "Bookmarks", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.BOOKMARKS)
                }
                MenuTile(Icons.Rounded.History, "History", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.HISTORY)
                }
                MenuTile(Icons.AutoMirrored.Rounded.ChromeReaderMode, "Zen Reader", Modifier.weight(1f)) {
                    controller.openReaderMode()
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuTile(Icons.Rounded.AutoFixHigh, "Zap Element", Modifier.weight(1f)) {
                    controller.startElementZapper()
                }
                MenuTile(Icons.Rounded.PictureInPictureAlt, "PiP Video", Modifier.weight(1f)) {
                    controller.requestPip()
                }
                MenuTile(Icons.Rounded.Code, "UserScripts", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.USERSCRIPTS)
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuTile(Icons.Rounded.Search, "Find in Page", Modifier.weight(1f)) {
                    controller.toggleFindInPage(true)
                }
                MenuTile(Icons.Rounded.Shield, "Fix Level (${activeTab.bypassLevel.shortLabel})", Modifier.weight(1f)) {
                    onDismiss()
                    controller.escalateBypassLevel()
                }
                MenuTile(Icons.Rounded.Settings, "Settings", Modifier.weight(1f)) {
                    controller.openRoute(BrowserScreenRoute.SETTINGS)
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { controller.requestBurnConfirm() },
                    border = BorderStroke(1.dp, ZeeRose),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ZeeRose),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Burn Now", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }

                Button(
                    onClick = { controller.shutdownForZeroBatteryDrain(finishActivity = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = ZeeRose, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(44.dp)
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Exit (0% Battery)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun CommandToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (active) pal.cardElevated else pal.card,
        border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) accent else pal.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(if (active) accent else pal.bg, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = title,
                    tint = if (active) Color.White else pal.textSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = pal.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(subtitle, color = if (active) accent else pal.textSecondary, fontSize = 10.5.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MenuTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.dp, pal.border)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = pal.primary, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, fontSize = 10.5.sp, color = pal.textPrimary, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
