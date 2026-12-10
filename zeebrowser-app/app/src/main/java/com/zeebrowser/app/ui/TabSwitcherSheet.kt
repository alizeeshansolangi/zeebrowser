package com.zeebrowser.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.BrowserTab
import com.zeebrowser.app.ui.theme.LocalZeePalette

@Composable
fun TabGalleryScreen(
    controller: BrowserController,
    onBack: () -> Unit
) {
    val pal = LocalZeePalette.current
    val tabs by controller.tabs.collectAsState()
    val activeTabId by controller.activeTabId.collectAsState()
    val vaultLockEnabled by controller.vaultLockEnabled.collectAsState()
    val vaultUnlocked by controller.vaultUnlocked.collectAsState()

    val normalCount = tabs.count { !it.isIncognito }
    val incognitoCount = tabs.count { it.isIncognito }
    val currentIsIncognito = tabs.firstOrNull { it.id == activeTabId }?.isIncognito ?: false

    var showIncognito by remember(currentIsIncognito) { mutableStateOf(currentIsIncognito) }
    val visibleTabs = remember(tabs, showIncognito) {
        tabs.filter { it.isIncognito == showIncognito }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pal.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = pal.surface, border = BorderStroke(1.dp, pal.border)) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = pal.textPrimary)
                    }
                    Text(
                        text = "Tab Gallery",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { controller.hibernateInactiveTabs(forceNow = true) }) {
                        Text("Hibernate", color = pal.primary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { controller.closeAllTabs() }) {
                        Text("Close All", color = pal.textSecondary, fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pal.bg)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GalleryFilterChip(
                        label = "Tabs ($normalCount)",
                        selected = !showIncognito,
                        activeBg = pal.primary,
                        activeFg = pal.onPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = { showIncognito = false }
                    )
                    GalleryFilterChip(
                        label = "Incognito ($incognitoCount)",
                        selected = showIncognito,
                        activeBg = pal.incognito,
                        activeFg = Color.White,
                        modifier = Modifier.weight(1f),
                        onClick = { showIncognito = true }
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (showIncognito && vaultLockEnabled && !vaultUnlocked) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = pal.incognito, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Private Vault Locked", color = pal.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("Verify biometric or PIN to view Incognito tabs", color = pal.textSecondary, fontSize = 12.5.sp)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { controller.unlockVault() },
                            colors = ButtonDefaults.buttonColors(containerColor = pal.incognito, contentColor = Color.White)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock Vault")
                        }
                    }
                }
            } else if (visibleTabs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (showIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = pal.textSecondary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (showIncognito) "No incognito tabs open" else "No regular tabs open",
                            color = pal.textSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleTabs, key = { it.id }) { tab ->
                        TabPreviewCard(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            preview = remember(tab.id, tab.url) { controller.getTabPreview(tab.id) },
                            onSelect = { controller.switchTab(tab.id) },
                            onClose = { controller.closeTab(tab.id) }
                        )
                    }
                }
            }
        }

        Surface(color = pal.surface, border = BorderStroke(1.dp, pal.border)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { controller.openUrlInNewTab("about:home", incognito = false) },
                    colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("New Tab", fontWeight = FontWeight.ExtraBold)
                }

                OutlinedButton(
                    onClick = { controller.openUrlInNewTab("about:home", incognito = true) },
                    border = BorderStroke(1.dp, pal.incognito),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = pal.incognito),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Incognito", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun GalleryFilterChip(
    label: String,
    selected: Boolean,
    activeBg: Color,
    activeFg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) activeBg else Color.Transparent,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) activeFg else pal.textSecondary
            )
        }
    }
}

@Composable
private fun TabPreviewCard(
    tab: BrowserTab,
    isActive: Boolean,
    preview: android.graphics.Bitmap?,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    val pal = LocalZeePalette.current
    val accent = if (tab.isIncognito) pal.incognito else pal.primary
    val host = if (tab.url == "about:home") "Home" else (UrlUtils.extractHost(tab.url) ?: tab.url)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = pal.card,
        border = BorderStroke(if (isActive) 2.dp else 1.dp, if (isActive) accent else pal.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pal.cardElevated)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = host.firstOrNull()?.uppercaseChar()?.toString() ?: "Z",
                        color = if (tab.isIncognito) Color.White else pal.onPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.title.ifBlank { host },
                    color = pal.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClose, modifier = Modifier.size(22.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close tab",
                        tint = pal.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .background(if (tab.isIncognito) Color(0xFF140D24) else pal.bg),
                contentAlignment = Alignment.Center
            ) {
                if (preview != null && !preview.isRecycled && tab.url != "about:home") {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = tab.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            if (tab.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = host,
                            color = pal.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (tab.isHibernated) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = pal.surface,
                        border = BorderStroke(1.dp, pal.border),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = pal.primary, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Sleeping", color = pal.primary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (tab.detectedMedia.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = pal.surface,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = "${tab.detectedMedia.size} media",
                            color = pal.primary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
