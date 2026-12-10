package com.zeebrowser.app.ui

import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.DownloadCategory
import com.zeebrowser.app.data.DownloadItem
import com.zeebrowser.app.data.DownloadStatus
import com.zeebrowser.app.data.SegmentProgress
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeAmber
import com.zeebrowser.app.ui.theme.ZeeEmerald
import com.zeebrowser.app.ui.theme.ZeeRose
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    controller: BrowserController,
    onBack: () -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current
    val downloads by controller.orchestrator.downloads.collectAsState()
    val defaultThreads by controller.defaultThreads.collectAsState()
    val vaultLockEnabled by controller.vaultLockEnabled.collectAsState()
    val vaultUnlocked by controller.vaultUnlocked.collectAsState()

    var selectedCategory by remember { mutableStateOf(DownloadCategory.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDeleteItem by remember { mutableStateOf<DownloadItem?>(null) }

    val filtered = remember(downloads, selectedCategory) {
        when (selectedCategory) {
            DownloadCategory.ALL -> downloads.filter { !it.isPrivate }
            DownloadCategory.PRIVATE -> downloads.filter { it.isPrivate || it.isVaultFile }
            else -> downloads.filter { !it.isPrivate && DownloadCategory.classify(it.fileName, it.mediaType) == selectedCategory }
        }
    }

    Scaffold(
        containerColor = pal.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = pal.surface, titleContentColor = pal.textPrimary),
                title = { Text("Downloads (${downloads.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = pal.textPrimary)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = pal.primary,
                contentColor = pal.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add URL")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadCategory.entries.forEach { cat ->
                    val selected = selectedCategory == cat
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) pal.primary else pal.card,
                        border = BorderStroke(1.dp, if (selected) pal.primary else pal.border),
                        modifier = Modifier.clickable { selectedCategory = cat }
                    ) {
                        Text(
                            text = cat.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) pal.onPrimary else pal.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (selectedCategory == DownloadCategory.PRIVATE && vaultLockEnabled && !vaultUnlocked) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = pal.incognito, modifier = Modifier.size(46.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Secure Vault Locked", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("Sandboxed .nomedia folder • Hidden from Gallery", color = pal.textSecondary, fontSize = 12.sp)
                        Spacer(Modifier.height(14.dp))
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
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No downloads in ${selectedCategory.label}.",
                        color = pal.textSecondary,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedCategory == DownloadCategory.PRIVATE) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = pal.card,
                                border = BorderStroke(1.dp, pal.incognito)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = pal.incognito,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Secure Vault Unlocked",
                                            color = pal.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            "Auto-locks & stops video on screen off",
                                            color = pal.textSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Button(
                                        onClick = { controller.lockVaultNow() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = pal.incognito,
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Lock Vault Now", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    items(filtered, key = { it.id }) { item ->
                        DownloadCard(
                            item = item,
                            onPause = { controller.orchestrator.pauseDownload(item.id) },
                            onResume = { controller.orchestrator.resumeDownload(item.id) },
                            onLockVault = { controller.lockVaultNow() },
                            onMoveToVault = {
                                val moved = controller.orchestrator.moveToSecureVault(item.id)
                                Toast.makeText(
                                    context,
                                    if (moved) "Moved to Secure Vault (.nomedia) & removed from Gallery" else "Move failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDelete = { pendingDeleteItem = item },
                            onOpen = {
                                if (item.isVaultFile) {
                                    controller.openVaultPlayer(item)
                                } else {
                                    openDownloadedFile(context, item)
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    pendingDeleteItem?.let { itemToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            containerColor = pal.surface,
            title = {
                Text(
                    text = if (itemToDelete.isVaultFile) "Zero-Trace Delete from Vault?" else "Delete File Permanently?",
                    color = ZeeRose,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (itemToDelete.isVaultFile) {
                        "\"${itemToDelete.fileName}\" will be overwritten with zeros and permanently erased from Secure Vault storage."
                    } else {
                        "\"${itemToDelete.fileName}\" will be permanently deleted from your phone's storage & Downloads app, not just removed from this list."
                    },
                    color = pal.textPrimary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.deleteDownloadPermanently(itemToDelete.id)
                        pendingDeleteItem = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZeeRose, contentColor = Color.White)
                ) {
                    Text("Delete Permanently", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddDialog) {
        var urlInput by remember { mutableStateOf("") }
        var nameInput by remember { mutableStateOf("") }
        var threads by remember { mutableFloatStateOf(defaultThreads.toFloat()) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = pal.surface,
            title = { Text("Add Turbo Download") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("File or .m3u8 stream URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Custom file name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val tCount = threads.roundToInt().coerceIn(1, 16)
                    Text("Parallel streams: $tCount", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Slider(
                        value = threads,
                        onValueChange = { threads = it },
                        valueRange = 1f..16f,
                        steps = 14
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            controller.startDirectUrlDownload(
                                urlInput,
                                nameInput,
                                threads.roundToInt().coerceIn(1, 16),
                                saveToVault = selectedCategory == DownloadCategory.PRIVATE
                            )
                            showAddDialog = false
                        }
                    }
                ) { Text("Download") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DownloadCard(
    item: DownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onLockVault: () -> Unit,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit
) {
    val pal = LocalZeePalette.current
    val statusColor = when (item.status) {
        DownloadStatus.COMPLETED -> ZeeEmerald
        DownloadStatus.FAILED, DownloadStatus.CANCELED -> ZeeRose
        DownloadStatus.PAUSED -> ZeeAmber
        else -> pal.primary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = pal.card,
        border = BorderStroke(1.dp, if (item.isVaultFile) pal.incognito else pal.border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = pal.bg,
                    border = BorderStroke(1.dp, if (item.isVaultFile) pal.incognito else statusColor)
                ) {
                    Text(
                        text = if (item.isVaultFile) "VAULT • ${item.mediaType.label}" else "${item.mediaType.label} • ${item.threadCount}x",
                        color = if (item.isVaultFile) pal.incognito else statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.fileName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = pal.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))

            if (item.segments.size > 1 && item.status != DownloadStatus.COMPLETED) {
                SegmentedProgressBar(segments = item.segments)
            } else {
                val pct = when {
                    item.status == DownloadStatus.COMPLETED -> 1f
                    item.totalBytes > 0L -> (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                    item.hlsTotalSegments > 0 -> (item.hlsDoneSegments.toFloat() / item.hlsTotalSegments.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (item.status.isActive && pct == 0f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = pal.primary)
                } else {
                    LinearProgressIndicator(
                        progress = { pct },
                        color = statusColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            val detailText = when (item.status) {
                DownloadStatus.COMPLETED -> if (item.isVaultFile) "In Secure Vault • ${UrlUtils.formatBytes(item.downloadedBytes)}"
                else "Completed • ${UrlUtils.formatBytes(item.downloadedBytes)}"
                DownloadStatus.FAILED -> "Failed: ${item.errorMessage ?: "Unknown error"}"
                DownloadStatus.PAUSED -> {
                    if (!item.errorMessage.isNullOrBlank()) "${item.errorMessage} • ${UrlUtils.formatBytes(item.downloadedBytes)}"
                    else "Paused • ${UrlUtils.formatBytes(item.downloadedBytes)} / ${UrlUtils.formatBytes(item.totalBytes)}"
                }
                DownloadStatus.MERGING -> "Merging stream segments..."
                DownloadStatus.PROBING -> "Probing server & range support..."
                DownloadStatus.CANCELED -> "Canceled"
                else -> buildString {
                    if (!item.errorMessage.isNullOrBlank()) append(item.errorMessage).append(" ")
                    append(UrlUtils.formatBytes(item.downloadedBytes))
                    if (item.totalBytes > 0L) append(" / ${UrlUtils.formatBytes(item.totalBytes)}")
                    if (item.hlsTotalSegments > 0) append(" (${item.hlsDoneSegments}/${item.hlsTotalSegments} segs)")
                    if (item.speedBytesPerSec > 0L) append(" • ${UrlUtils.formatSpeed(item.speedBytesPerSec)}")
                    if (item.etaSeconds >= 0L) append(" • ETA ${UrlUtils.formatEta(item.etaSeconds)}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = detailText,
                    fontSize = 11.sp,
                    color = pal.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // 1-Click Move to Secure Vault for normal completed downloads, or real Lock Vault for Vault items
                if (item.status == DownloadStatus.COMPLETED && !item.isVaultFile) {
                    IconButton(onClick = onMoveToVault, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move to Secure Vault", tint = pal.incognito, modifier = Modifier.size(17.dp))
                    }
                } else if (item.isVaultFile) {
                    IconButton(onClick = onLockVault, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Lock Secure Vault",
                            tint = pal.incognito,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                when (item.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause", modifier = Modifier.size(18.dp))
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(onClick = onResume, modifier = Modifier.size(32.dp)) {
                            Icon(
                                if (item.status == DownloadStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                                contentDescription = "Resume",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        IconButton(onClick = onOpen, modifier = Modifier.size(32.dp)) {
                            Icon(
                                if (item.isVaultFile) Icons.Rounded.PlayArrow else Icons.Rounded.FolderOpen,
                                contentDescription = if (item.isVaultFile) "Watch in Vault" else "Open",
                                tint = ZeeEmerald,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    else -> {}
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ZeeRose, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SegmentedProgressBar(segments: List<SegmentProgress>) {
    val pal = LocalZeePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        segments.forEach { seg ->
            val ratio = if (seg.totalBytes > 0L) {
                (seg.downloadedBytes.toFloat() / seg.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(pal.bg)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .fillMaxHeight()
                        .background(if (ratio >= 0.999f) ZeeEmerald else pal.primary)
                )
            }
        }
    }
}

private fun openDownloadedFile(context: android.content.Context, item: DownloadItem) {
    runCatching {
        val uri = if (item.savePath.startsWith("content://")) {
            Uri.parse(item.savePath)
        } else {
            val file = File(item.savePath)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val ext = item.fileName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    }.onFailure {
        Toast.makeText(context, "Saved in Downloads/ZeeBrowser/${item.fileName}", Toast.LENGTH_LONG).show()
    }
}
