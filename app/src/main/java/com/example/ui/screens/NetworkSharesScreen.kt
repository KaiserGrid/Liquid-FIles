package com.example.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NetworkShareEntity
import com.example.data.model.FileItem
import com.example.ui.viewmodel.NetworkBrowserState
import java.util.UUID

@Composable
fun NetworkSharesScreen(
    shares: List<NetworkShareEntity>,
    browserState: NetworkBrowserState,
    onSaveShare: (NetworkShareEntity, String) -> Unit,
    onDeleteShare: (NetworkShareEntity) -> Unit,
    onOpenShare: (NetworkShareEntity) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onNavigateBackInShare: () -> Boolean,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    BackHandler {
        if (!onNavigateBackInShare()) onBack()
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (!onNavigateBackInShare()) onBack() },
                    modifier = Modifier.testTag("network_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        browserState.activeShare?.alias ?: stringResource(R.string.network_shares_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        browserState.activeShare?.let { "${it.protocol} • ${it.host} • ${browserState.currentPath.ifBlank { "/" }}" }
                            ?: "SMB v2/v3, SFTP, FTP/FTPS & WebDAV",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        floatingActionButton = {
            if (browserState.activeShare == null) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("network_add_share_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Network Share")
                }
            }
        }
    ) { innerPadding ->
        val active = browserState.activeShare
        if (active == null) {
            if (shares.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Lan,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("No network shares yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap + to add a NAS, home PC (SMB), SFTP server, FTP/FTPS, or WebDAV endpoint.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(shares, key = { it.id }) { share ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenShare(share) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(share.alias, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${share.protocol} • ${share.host}:${share.port}" +
                                            if (share.shareName.isNotBlank()) " / ${share.shareName}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteShare(share) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove Share", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            when {
                browserState.isBusy -> Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                browserState.errorMessage != null -> Box(
                    Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Connection error: ${browserState.errorMessage}",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(browserState.files, key = { it.id }) { item ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().clickable { onOpenItem(item) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (item.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                    if (!item.isDirectory) {
                                        Text(
                                            Formatter.formatShortFileSize(context, item.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddNetworkShareDialog(
            onDismiss = { showAddDialog = false },
            onSave = { share, pw ->
                onSaveShare(share, pw)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AddNetworkShareDialog(
    onDismiss: () -> Unit,
    onSave: (NetworkShareEntity, String) -> Unit
) {
    val protocols = listOf("SMB", "SFTP", "FTP", "FTPS", "WEBDAV")
    var protocol by remember { mutableStateOf("SMB") }
    var alias by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("445") }
    var shareName by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf("/") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Network Share") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(protocols) { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = {
                                protocol = p
                                port = when (p) {
                                    "SMB" -> "445"
                                    "SFTP" -> "22"
                                    "FTP", "FTPS" -> "21"
                                    else -> "443"
                                }
                            },
                            label = { Text(p) }
                        )
                    }
                }
                OutlinedTextField(alias, { alias = it }, label = { Text("Alias (e.g. Home NAS)") }, singleLine = true)
                OutlinedTextField(host, { host = it }, label = { Text("Host / IP Address") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        port, { port = it.filter(Char::isDigit) },
                        label = { Text("Port") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    if (protocol == "SMB") {
                        OutlinedTextField(
                            shareName, { shareName = it },
                            label = { Text("Share Name") }, singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                    } else {
                        OutlinedTextField(
                            basePath, { basePath = it },
                            label = { Text("Base Path") }, singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                }
                OutlinedTextField(username, { username = it }, label = { Text("Username (optional)") }, singleLine = true)
                OutlinedTextField(
                    password, { password = it },
                    label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entity = NetworkShareEntity(
                        id = UUID.randomUUID().toString(),
                        alias = alias.ifBlank { "$protocol @ $host" },
                        protocol = protocol,
                        host = host.trim(),
                        port = port.toIntOrNull() ?: 445,
                        username = username.trim(),
                        basePath = basePath.trim().ifBlank { "/" },
                        shareName = shareName.trim(),
                        useHttps = protocol == "WEBDAV" && port != "80"
                    )
                    onSave(entity, password)
                },
                enabled = host.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
