package com.zeebrowser.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeebrowser.app.data.UserScriptItem
import com.zeebrowser.app.ui.theme.ZeeRose
import com.zeebrowser.app.ui.theme.ZeeSky

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserScriptsScreen(
    controller: BrowserController,
    onBack: () -> Unit
) {
    val scripts by controller.userScripts.collectAsState()
    var editingScript by remember { mutableStateOf<UserScriptItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("UserScripts (${scripts.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingScript = null
                    showEditor = true
                },
                containerColor = ZeeSky,
                contentColor = Color(0xFF082F49)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add UserScript")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = "UserScripts inject custom JavaScript into matching pages automatically on load (zero background battery drain).",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(scripts, key = { it.id }) { script ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingScript = script
                                showEditor = true
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(script.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Match: ${script.matchPattern}", fontSize = 11.sp, color = ZeeSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(
                                checked = script.enabled,
                                onCheckedChange = { controller.toggleUserScript(script.id, it) }
                            )
                            IconButton(
                                onClick = { controller.deleteUserScript(script.id) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ZeeRose, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        val current = editingScript
        var name by remember(current) { mutableStateOf(current?.name ?: "") }
        var pattern by remember(current) { mutableStateOf(current?.matchPattern ?: "*://*/*") }
        var code by remember(current) { mutableStateOf(current?.code ?: "") }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (current == null) "New UserScript" else "Edit UserScript") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("Match URL pattern (e.g. *://*.youtube.com/*)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("JavaScript code") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank() && code.isNotBlank()) {
                            controller.upsertUserScript(
                                UserScriptItem(
                                    id = current?.id ?: 0L,
                                    name = name,
                                    matchPattern = pattern,
                                    code = code,
                                    enabled = current?.enabled ?: true
                                )
                            )
                            showEditor = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) { Text("Cancel") }
            }
        )
    }
}
