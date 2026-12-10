package com.zeebrowser.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.zeebrowser.app.browser.MediaSnifferEngine
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.browser.VideoThumbnailCache
import com.zeebrowser.app.data.DetectedMedia
import com.zeebrowser.app.data.MediaType
import com.zeebrowser.app.data.MediaVariantOption
import com.zeebrowser.app.download.HlsVariant
import com.zeebrowser.app.download.ParallelHttpDownloader
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeEmerald
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdmMediaBottomSheet(
    controller: BrowserController,
    onDismiss: () -> Unit
) {
    val pal = LocalZeePalette.current
    val tabs by controller.tabs.collectAsState()
    val activeTabId by controller.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val pendingManual by controller.pendingManualMedia.collectAsState()
    val defaultThreads by controller.defaultThreads.collectAsState()
    val autoDetectAdult by controller.autoDetectAdultVault.collectAsState()

    val suggestVault = (activeTab.isAdultSite || activeTab.isIncognito) && autoDetectAdult
    var saveToVault by remember(activeTab.id, suggestVault) { mutableStateOf(suggestVault) }

    val allMedia = remember(activeTab.detectedMedia, pendingManual) {
        val base = activeTab.detectedMedia
        val manual = pendingManual
        if (manual != null && base.none { it.url == manual.url }) {
            listOf(manual) + base
        } else {
            base
        }
    }

    var onlyOnScreen by remember { mutableStateOf(false) }
    val filteredMedia = remember(allMedia, onlyOnScreen) {
        if (!onlyOnScreen) allMedia
        else allMedia.filter { it.isPlaying || it.isVisible }.ifEmpty { allMedia }
    }

    var selectedMedia by remember(filteredMedia) {
        mutableStateOf(pendingManual ?: filteredMedia.firstOrNull())
    }
    var selectedDirectVariant by remember(selectedMedia?.id) {
        mutableStateOf(selectedMedia?.variants?.firstOrNull())
    }
    var threadsSlider by remember { mutableFloatStateOf(defaultThreads.toFloat()) }
    var hlsVariants by remember(selectedMedia?.id) { mutableStateOf<List<HlsVariant>>(emptyList()) }
    var selectedHlsVariant by remember(selectedMedia?.id) { mutableStateOf<HlsVariant?>(null) }
    var probingHls by remember(selectedMedia?.id) { mutableStateOf(false) }

    var customFileName by remember(selectedMedia?.id, selectedDirectVariant?.url, selectedHlsVariant?.url) {
        mutableStateOf(
            buildDefaultFileName(
                media = selectedMedia,
                variantLabel = selectedHlsVariant?.resolution ?: selectedDirectVariant?.label,
                chosenUrl = selectedHlsVariant?.url ?: selectedDirectVariant?.url ?: selectedMedia?.url
            )
        )
    }

    LaunchedEffect(selectedMedia?.id) {
        val sel = selectedMedia ?: return@LaunchedEffect
        if (sel.mediaType == MediaType.VIDEO_HLS || sel.url.contains(".m3u8", true)) {
            probingHls = true
            val variants = controller.probeHlsVariants(sel)
            hlsVariants = variants
            selectedHlsVariant = variants.firstOrNull()
            probingHls = false
        } else {
            hlsVariants = emptyList()
            selectedHlsVariant = null
            probingHls = false
        }
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(pal.card),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = pal.primary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Media Grabber", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = pal.textPrimary)
                    Text("${allMedia.size} item(s) on this page", fontSize = 11.5.sp, color = pal.textSecondary)
                }
                if (allMedia.isNotEmpty()) {
                    IconButton(onClick = { controller.clearDetectedMediaForActiveTab() }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear list", tint = pal.textSecondary)
                    }
                }
            }

            if (suggestVault) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = pal.cardElevated,
                    border = BorderStroke(1.dp, pal.incognito),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = pal.incognito, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Private/Adult site detected — Secure Vault recommended",
                            color = pal.incognito,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (allMedia.any { it.isPlaying || it.isVisible }) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !onlyOnScreen,
                        onClick = { onlyOnScreen = false },
                        label = { Text("All (${allMedia.size})", fontSize = 11.5.sp) }
                    )
                    FilterChip(
                        selected = onlyOnScreen,
                        onClick = { onlyOnScreen = true },
                        label = { Text("Playing / On Screen", fontSize = 11.5.sp) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            if (filteredMedia.isEmpty()) {
                Text(
                    text = "No videos or files detected on this page yet. Start playing a video or tap a download link.",
                    color = pal.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredMedia, key = { it.id }) { item ->
                        val isSelected = selectedMedia?.id == item.id
                        MediaGrabberCard(
                            media = item,
                            selected = isSelected,
                            selectedVariantUrl = if (isSelected) selectedDirectVariant?.url else null,
                            onSelectCard = {
                                selectedMedia = item
                                selectedDirectVariant = item.variants.firstOrNull()
                            },
                            onSelectVariant = { variant ->
                                selectedMedia = item
                                selectedDirectVariant = variant
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (probingHls) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = pal.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Checking stream resolutions...", fontSize = 12.sp, color = pal.textSecondary)
                    }
                    Spacer(Modifier.height(6.dp))
                } else if (hlsVariants.size > 1) {
                    Text("Stream Quality", fontSize = 11.5.sp, color = pal.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        hlsVariants.take(5).forEach { variant ->
                            FilterChip(
                                selected = selectedHlsVariant?.url == variant.url,
                                onClick = { selectedHlsVariant = variant },
                                label = { Text(variant.resolution ?: variant.label, fontSize = 11.5.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                OutlinedTextField(
                    value = customFileName,
                    onValueChange = { customFileName = it },
                    label = { Text("Save as") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                // Destination Selector: Normal Folder vs Secure Vault (.nomedia)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (!saveToVault) pal.primary else pal.card,
                        border = BorderStroke(1.dp, if (!saveToVault) pal.primary else pal.border),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { saveToVault = false }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (!saveToVault) pal.onPrimary else pal.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Normal Folder",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!saveToVault) pal.onPrimary else pal.textPrimary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (saveToVault) pal.incognito else pal.card,
                        border = BorderStroke(1.dp, if (saveToVault) pal.incognito else pal.border),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { saveToVault = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (saveToVault) Color.White else pal.incognito,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Secure Vault",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (saveToVault) Color.White else pal.textPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                val threads = threadsSlider.roundToInt().coerceIn(1, 16)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Parallel Streams", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = pal.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 8, 12, 16).forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (threads == preset) pal.primary else pal.card,
                                border = BorderStroke(1.dp, if (threads == preset) pal.primary else pal.border),
                                modifier = Modifier.clickable { threadsSlider = preset.toFloat() }
                            ) {
                                Text(
                                    text = "${preset}x",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (threads == preset) pal.onPrimary else pal.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
                Slider(
                    value = threadsSlider,
                    onValueChange = { threadsSlider = it },
                    valueRange = 1f..16f,
                    steps = 14
                )

                Button(
                    onClick = {
                        val target = selectedMedia ?: return@Button
                        val chosenUrl = selectedHlsVariant?.url ?: selectedDirectVariant?.url
                        controller.startDownloadFromMedia(
                            media = target,
                            overrideUrl = chosenUrl,
                            customFileName = customFileName,
                            threads = threads,
                            saveToVault = saveToVault
                        )
                    },
                    enabled = selectedMedia != null && customFileName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (saveToVault) pal.incognito else pal.primary,
                        contentColor = if (saveToVault) Color.White else pal.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(if (saveToVault) Icons.Rounded.Lock else Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (saveToVault) "Save to Secure Vault ($threads streams)" else "Start Download ($threads streams)",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaGrabberCard(
    media: DetectedMedia,
    selected: Boolean,
    selectedVariantUrl: String?,
    onSelectCard: () -> Unit,
    onSelectVariant: (MediaVariantOption) -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current
    val durationText = MediaSnifferEngine.formatDuration(media.durationSec)
    var frameBitmap by remember(media.url) { mutableStateOf<Bitmap?>(VideoThumbnailCache.getCached(media.url)) }

    LaunchedEffect(media.url, media.thumbnailUrl) {
        if (media.thumbnailUrl.isNullOrBlank() && frameBitmap == null) {
            frameBitmap = VideoThumbnailCache.loadFrame(
                url = media.url,
                referer = media.referer,
                userAgent = media.userAgent
            )
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelectCard),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) pal.cardElevated else pal.card,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) pal.primary else pal.border)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(102.dp)
                        .height(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(pal.bg),
                    contentAlignment = Alignment.Center
                ) {
                    if (!media.thumbnailUrl.isNullOrBlank()) {
                        val req = remember(media.thumbnailUrl, media.referer, media.userAgent) {
                            ImageRequest.Builder(context)
                                .data(media.thumbnailUrl)
                                .apply {
                                    media.referer?.let { addHeader("Referer", it) }
                                    media.userAgent?.let { addHeader("User-Agent", it) }
                                }
                                .crossfade(true)
                                .build()
                        }
                        SubcomposeAsyncImage(
                            model = req,
                            contentDescription = media.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            error = {
                                if (frameBitmap != null) {
                                    Image(
                                        bitmap = frameBitmap!!.asImageBitmap(),
                                        contentDescription = media.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = pal.primary, modifier = Modifier.size(26.dp))
                                }
                            },
                            loading = {
                                Icon(Icons.Rounded.Movie, contentDescription = null, tint = pal.primary, modifier = Modifier.size(22.dp))
                            }
                        )
                    } else if (frameBitmap != null) {
                        Image(
                            bitmap = frameBitmap!!.asImageBitmap(),
                            contentDescription = media.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.Movie, contentDescription = null, tint = pal.primary, modifier = Modifier.size(26.dp))
                    }

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = pal.bg,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = media.mediaType.label,
                            color = pal.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }

                    if (durationText != null) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = pal.bg,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = durationText,
                                color = pal.textPrimary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    if (media.isPlaying || media.isVisible) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 2.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = ZeeEmerald, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = if (media.isPlaying) "PLAYING NOW" else "ON SCREEN",
                                color = ZeeEmerald,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Text(
                        text = media.title.ifBlank { UrlUtils.extractHost(media.url) ?: "Media stream" },
                        color = pal.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(2.dp))

                    val meta = buildString {
                        if (media.contentLength > 0L) append(UrlUtils.formatBytes(media.contentLength)).append(" • ")
                        append(UrlUtils.extractHost(media.url) ?: "stream")
                    }
                    Text(meta, fontSize = 10.5.sp, color = pal.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (selected) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = ZeeEmerald, modifier = Modifier.size(20.dp))
                }
            }

            if (media.variants.size > 1) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    media.variants.forEach { variant ->
                        val activeChip = (selectedVariantUrl ?: media.url) == variant.url
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (activeChip) pal.primary else pal.bg,
                            border = BorderStroke(1.dp, if (activeChip) pal.primary else pal.border),
                            modifier = Modifier.clickable { onSelectVariant(variant) }
                        ) {
                            Text(
                                text = variant.label,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeChip) pal.onPrimary else pal.textPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildDefaultFileName(
    media: DetectedMedia?,
    variantLabel: String?,
    chosenUrl: String?
): String {
    if (media == null) return "video.mp4"
    val targetUrl = chosenUrl ?: media.url
    val ext = MediaSnifferEngine.extractExtension(targetUrl)
        ?.takeIf { it != "m3u8" && it != "mpd" }
        ?: when (media.mediaType) {
            MediaType.VIDEO_HLS, MediaType.VIDEO_DIRECT, MediaType.VIDEO_DASH -> "mp4"
            MediaType.AUDIO -> "m4a"
            MediaType.FILE -> ParallelHttpDownloader.extractFileName(targetUrl, mimeType = media.mimeType)
                .substringAfterLast('.', "bin")
        }

    val title = media.title.trim()
    return if (!MediaSnifferEngine.isGenericTitle(title)) {
        val base = UrlUtils.sanitizeFileName(title.take(65), "video")
            .substringBeforeLast('.', title.take(65))
        val suffix = variantLabel?.takeIf { it.isNotBlank() && !it.equals(media.mediaType.label, true) }
            ?.replace(" ", "_")
            ?.let { "_$it" }.orEmpty()
        UrlUtils.sanitizeFileName("$base$suffix.$ext")
    } else {
        ParallelHttpDownloader.extractFileName(targetUrl, mimeType = media.mimeType)
    }
}
