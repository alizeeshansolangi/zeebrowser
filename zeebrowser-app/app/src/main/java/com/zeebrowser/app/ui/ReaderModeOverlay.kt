package com.zeebrowser.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.data.ReaderArticle
import com.zeebrowser.app.ui.theme.LocalZeePalette

private enum class ReaderThemeMode(val label: String, val bg: Color, val fg: Color, val sub: Color) {
    DARK("Dark", Color(0xFF0F141D), Color(0xFFE2E8F0), Color(0xFF94A3B8)),
    SEPIA("Sepia", Color(0xFFF4ECD8), Color(0xFF3B2F21), Color(0xFF705E4A)),
    OLED("Black", Color(0xFF000000), Color(0xFFE5E7EB), Color(0xFF9CA3AF))
}

@Composable
fun ReaderModeOverlay(
    article: ReaderArticle,
    onExportPdf: () -> Unit,
    onClose: () -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current
    var fontSizeSp by remember { mutableIntStateOf(17) }
    var theme by remember { mutableStateOf(ReaderThemeMode.DARK) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = pal.surface, border = BorderStroke(1.dp, pal.border)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Exit reader", tint = pal.textPrimary)
                }
                Text(
                    text = "Zen Reader • ${article.readTimeMinutes} min",
                    color = pal.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Font size controls
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = pal.card,
                    border = BorderStroke(1.dp, pal.border),
                    modifier = Modifier.clickable { if (fontSizeSp > 13) fontSizeSp -= 2 }
                ) {
                    Text("A-", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = pal.card,
                    border = BorderStroke(1.dp, pal.border),
                    modifier = Modifier.clickable { if (fontSizeSp < 26) fontSizeSp += 2 }
                ) {
                    Text("A+", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Spacer(Modifier.width(6.dp))

                IconButton(onClick = {
                    val _unused = context
                    onExportPdf()
                }) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Save PDF", tint = pal.primary)
                }
            }
        }

        // Theme switcher bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReaderThemeMode.entries.forEach { mode ->
                val selected = theme == mode
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) pal.primary else pal.card,
                    border = BorderStroke(1.dp, if (selected) pal.primary else pal.border),
                    modifier = Modifier.clickable { theme = mode }
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) pal.onPrimary else pal.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = article.title,
                color = theme.fg,
                fontSize = (fontSizeSp + 6).sp,
                lineHeight = (fontSizeSp + 12).sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (article.byline.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(text = article.byline, color = theme.sub, fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))

            if (article.paragraphs.isEmpty()) {
                Text(
                    text = "No long-form article text detected on this page.",
                    color = theme.sub,
                    fontSize = fontSizeSp.sp
                )
            } else {
                article.paragraphs.forEach { para ->
                    Text(
                        text = para,
                        color = theme.fg,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.55f).sp,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                }
            }
        }
    }
}
