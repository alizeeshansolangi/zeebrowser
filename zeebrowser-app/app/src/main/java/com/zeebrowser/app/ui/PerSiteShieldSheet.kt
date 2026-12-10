package com.zeebrowser.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.SiteAdBlockMode
import com.zeebrowser.app.data.SiteRule
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerSiteShieldSheet(
    controller: BrowserController,
    onDismiss: () -> Unit
) {
    val pal = LocalZeePalette.current
    val tabs by controller.tabs.collectAsState()
    val activeTabId by controller.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val siteRules by controller.siteRules.collectAsState()

    val host = UrlUtils.extractHost(activeTab.url) ?: "unknown"
    val rule = siteRules[host] ?: SiteRule(host = host)
    val zappedCount = remember(host) { controller.zappedCountForHost(host) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = pal.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = ZeeEmerald, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Site Privacy Shield", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("$host • ${activeTab.blockedAdCount} blocked", color = pal.textSecondary, fontSize = 12.sp)
                }
            }

            Text("Ad-Shield Level", color = pal.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SiteAdBlockMode.entries.forEach { mode ->
                    val selected = rule.adBlockMode == mode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) pal.primary else pal.card,
                        border = BorderStroke(1.dp, if (selected) pal.primary else pal.border),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { controller.updateSiteRule(rule.copy(adBlockMode = mode)) }
                    ) {
                        Text(
                            text = mode.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) pal.onPrimary else pal.textPrimary,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                        )
                    }
                }
            }

            SiteShieldToggle(
                title = "Block 3rd-Party Cookies",
                subtitle = "Isolates cross-site tracking cookies on $host",
                checked = rule.blockThirdPartyCookies,
                onCheckedChange = { controller.updateSiteRule(rule.copy(blockThirdPartyCookies = it)) }
            )
            SiteShieldToggle(
                title = "Mute Video Autoplay",
                subtitle = "Require a tap before media auto-plays",
                checked = rule.muteAutoplay,
                onCheckedChange = { controller.updateSiteRule(rule.copy(muteAutoplay = it)) }
            )
            SiteShieldToggle(
                title = "Auto-Shred Cookies on Exit",
                subtitle = "Automatically wipe $host cookies when ZeeBrowser closes",
                checked = rule.autoShredCookies,
                onCheckedChange = { controller.updateSiteRule(rule.copy(autoShredCookies = it)) }
            )

            if (zappedCount > 0) {
                OutlinedButton(
                    onClick = {
                        controller.clearZappedElements(host)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore $zappedCount Zapped Element(s)")
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SiteShieldToggle(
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
                Text(title, color = pal.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(subtitle, color = pal.textSecondary, fontSize = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
