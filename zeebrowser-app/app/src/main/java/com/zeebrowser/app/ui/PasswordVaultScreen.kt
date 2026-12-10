package com.zeebrowser.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.browser.PasswordCrypto
import com.zeebrowser.app.browser.UrlUtils
import com.zeebrowser.app.data.SavedLogin
import com.zeebrowser.app.ui.theme.LocalZeePalette
import com.zeebrowser.app.ui.theme.ZeeEmerald
import com.zeebrowser.app.ui.theme.ZeeRose

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordVaultScreen(
    controller: BrowserController,
    onExportCsv: () -> Unit,
    onImportCsv: () -> Unit,
    onExportEncrypted: (passphrase: String) -> Unit,
    onImportEncrypted: (passphrase: String) -> Unit,
    onBack: () -> Unit
) {
    val pal = LocalZeePalette.current
    val context = LocalContext.current
    val logins by controller.savedLogins.collectAsState()
    var unlocked by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var revealedId by remember { mutableStateOf<Long?>(null) }
    var passphraseDialogMode by remember { mutableStateOf<String?>(null) } // "EXPORT" or "IMPORT"

    LaunchedEffect(Unit) {
        if (!unlocked) {
            controller.unlockVault { ok ->
                if (ok) unlocked = true
            }
        }
    }

    val filtered = remember(logins, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) logins
        else logins.filter { it.host.contains(q) || it.username.lowercase().contains(q) }
    }

    Scaffold(
        containerColor = pal.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = pal.surface, titleContentColor = pal.textPrimary),
                title = { Text("Password Vault (${logins.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = pal.textPrimary)
                    }
                }
            )
        },
        floatingActionButton = {
            if (unlocked) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = pal.primary,
                    contentColor = pal.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Login")
                }
            }
        }
    ) { padding ->
        if (!unlocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = pal.primary, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Hardware-Encrypted Password Vault", color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("AES-256-GCM inside AndroidKeyStore • Zero cloud backup", color = pal.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            controller.unlockVault { ok -> if (ok) unlocked = true }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with Fingerprint / PIN")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 12.dp)
            ) {
                // Export / Import Action Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Chrome CSV", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = onImportCsv, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import CSV", fontSize = 11.sp)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { passphraseDialogMode = "EXPORT" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Backup .zeebackup", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { passphraseDialogMode = "IMPORT" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restore .zeebackup", fontSize = 11.sp)
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search saved sites or usernames...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No logins saved yet.", color = pal.textSecondary)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { item ->
                            val isShown = revealedId == item.id
                            val decrypted = remember(item.id, isShown) {
                                if (isShown) PasswordCrypto.decrypt(item.encryptedPassword, item.iv) ?: "Error" else "••••••••••••"
                            }
                            SavedLoginCard(
                                item = item,
                                displayedPassword = decrypted,
                                revealed = isShown,
                                onToggleReveal = { revealedId = if (isShown) null else item.id },
                                onCopyPassword = {
                                    val pw = PasswordCrypto.decrypt(item.encryptedPassword, item.iv) ?: ""
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Password", pw))
                                    Toast.makeText(context, "Password copied", Toast.LENGTH_SHORT).show()
                                },
                                onDelete = { controller.deleteSavedLogin(item.id) }
                            )
                        }
                        item { Spacer(Modifier.height(76.dp)) }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var siteInput by remember { mutableStateOf("") }
        var userInput by remember { mutableStateOf("") }
        var passInput by remember { mutableStateOf(PasswordCrypto.generateStrongPassword(16)) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = pal.surface,
            title = { Text("Add Encrypted Login") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = siteInput, onValueChange = { siteInput = it }, label = { Text("Website (e.g. reddit.com)") }, singleLine = true)
                    OutlinedTextField(value = userInput, onValueChange = { userInput = it }, label = { Text("Username or Email") }, singleLine = true)
                    OutlinedTextField(value = passInput, onValueChange = { passInput = it }, label = { Text("Password") }, singleLine = true)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { passInput = PasswordCrypto.generateStrongPassword(16) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = pal.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Strong Password", color = pal.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (siteInput.isNotBlank() && passInput.isNotEmpty()) {
                        val url = UrlUtils.resolveInputToUrl(siteInput, controller.searchEngine.value)
                        val host = UrlUtils.extractHost(url) ?: siteInput.trim()
                        controller.addSavedLogin(host, url, userInput.trim(), passInput, "")
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    passphraseDialogMode?.let { mode ->
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { passphraseDialogMode = null },
            containerColor = pal.surface,
            title = { Text(if (mode == "EXPORT") "Set Backup Passphrase" else "Enter Backup Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your .zeebackup file is encrypted with AES-256-GCM + PBKDF2. Remember this passphrase!",
                        fontSize = 12.sp,
                        color = pal.textSecondary
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Master passphrase (min 4 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pass.length >= 4) {
                        val m = mode
                        passphraseDialogMode = null
                        if (m == "EXPORT") onExportEncrypted(pass) else onImportEncrypted(pass)
                    }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { passphraseDialogMode = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SavedLoginCard(
    item: SavedLogin,
    displayedPassword: String,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopyPassword: () -> Unit,
    onDelete: () -> Unit
) {
    val pal = LocalZeePalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.dp, pal.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.host, color = pal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.username.isNotBlank()) {
                    Text(item.username, color = pal.primary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(displayedPassword, color = if (revealed) ZeeEmerald else pal.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleReveal, modifier = Modifier.size(34.dp)) {
                Icon(if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Reveal", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onCopyPassword, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = pal.primary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ZeeRose, modifier = Modifier.size(18.dp))
            }
        }
    }
}
