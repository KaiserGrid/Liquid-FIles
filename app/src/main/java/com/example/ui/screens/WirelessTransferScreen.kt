package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.FileItem
import com.example.data.model.TransferDirection
import com.example.data.model.TransferLogEntry
import com.example.data.model.TransferProtocol
import com.example.data.wireless.QrCodeGenerator
import com.example.ui.components.LiquidCard
import com.example.ui.viewmodel.FileExplorerViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WirelessTransferScreen(viewModel: FileExplorerViewModel) {
    val wireless by viewModel.wirelessState.collectAsState()
    val saveFolderLabel by viewModel.wirelessSaveFolderLabel.collectAsState()
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var peerUrl by remember { mutableStateOf("") }
    var peerPin by remember { mutableStateOf("") }
    var trustSelfSigned by remember { mutableStateOf(true) }
    var selectedFileForSend by remember { mutableStateOf<FileItem?>(null) }
    var copiedUrl by remember { mutableStateOf(false) }

    // Real storage picker for adding files to the wireless share queue
    val addShareFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addSharedWirelessUri(uri)
        }
    }

    // Real storage picker for choosing a single file to push to a peer
    val pickSendFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.createFileItemFromUri(uri)?.let { item ->
                selectedFileForSend = item
            }
        }
    }

    // Real folder picker for received files destination
    val pickSaveFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Selected Folder"
            viewModel.setWirelessSaveFolder(treeUri.toString(), label)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "wireless_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Wireless Transfer",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Pick real files from device storage to send or receive over Wi-Fi",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f)
            )
        }

        // Receive Destination Folder Card
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Receive Save Folder", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = saveFolderLabel ?: "Default: Downloads/LiquidFiles",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { pickSaveFolderLauncher.launch(null) },
                    modifier = Modifier.testTag("wireless_pick_save_folder")
                ) {
                    Text("Choose", fontSize = 12.sp)
                }
            }
        }

        // Embedded HTTP/HTTPS Server Card
        LiquidCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wireless_server_card"),
            cornerRadius = 22.dp,
            borderWidth = if (wireless.isRunning) 1.5.dp else 1.dp,
            borderBrushOverride = if (wireless.isRunning) {
                Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFFB388FF)))
            } else null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .scale(if (wireless.isRunning) pulseScale else 1f)
                                .clip(CircleShape)
                                .background(
                                    if (wireless.isRunning) Color(0xFF00E5FF).copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.WifiTethering,
                                contentDescription = null,
                                tint = if (wireless.isRunning) Color(0xFF00B8D4) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (wireless.isRunning) "Server Live (${wireless.protocol.name})" else "Server Offline",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${wireless.sharedFiles.size} selected file(s) shared",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                            )
                        }
                    }

                    Button(
                        onClick = { viewModel.toggleWirelessServer() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (wireless.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("wireless_toggle_button")
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (wireless.isRunning) "Stop" else "Start", fontSize = 13.sp)
                    }
                }

                // Protocol chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = wireless.protocol == TransferProtocol.HTTP,
                        onClick = { viewModel.setWirelessProtocol(TransferProtocol.HTTP) },
                        label = { Text("HTTP :8080", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Http, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = wireless.protocol == TransferProtocol.HTTPS,
                        onClick = { viewModel.setWirelessProtocol(TransferProtocol.HTTPS) },
                        label = { Text("HTTPS :8443", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                }

                // PIN Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Require 6-digit PIN", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = if (wireless.requirePin) "PIN: ${wireless.accessPin}" else "Open on local Wi-Fi",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (wireless.requirePin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.regenerateWirelessPin() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Regenerate PIN", tint = MaterialTheme.colorScheme.primary)
                        }
                        Switch(
                            checked = wireless.requirePin,
                            onCheckedChange = { viewModel.setWirelessRequirePin(it) }
                        )
                    }
                }

                // Shared Files Selection Queue (picked directly from device storage!)
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Files Shared via Browser", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(
                        onClick = { addShareFilesLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("wireless_add_shared_files")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pick Files", fontSize = 12.sp)
                    }
                }
                if (wireless.sharedFiles.isEmpty()) {
                    Text(
                        text = "No files shared yet. Tap \"Pick Files\" to share real files from your phone.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        wireless.sharedFiles.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${file.name} (${formatSize(file.size)})",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { viewModel.removeSharedWirelessFile(file.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = wireless.isRunning) {
                    val pairingUrl = remember(wireless.serverUrl, wireless.requirePin, wireless.accessPin) {
                        if (wireless.requirePin && wireless.accessPin.isNotBlank()) {
                            "${wireless.serverUrl}?pin=${wireless.accessPin}"
                        } else wireless.serverUrl
                    }
                    val qrBitmap = remember(pairingUrl) {
                        QrCodeGenerator.generate(pairingUrl, 440)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Open in browser on PC or phone:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = wireless.serverUrl,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Wireless URL", wireless.serverUrl))
                                copiedUrl = true
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy URL", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (copiedUrl) Text("URL copied!", fontSize = 11.sp, color = Color(0xFF4CAF50))
                        if (qrBitmap != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White)
                                        .padding(8.dp)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "QR code to pair with $pairingUrl",
                                        modifier = Modifier
                                            .size(168.dp)
                                            .testTag("wireless_qr_code")
                                    )
                                }
                                Text(
                                    text = if (wireless.requirePin) "Scan to connect (includes PIN ${wireless.accessPin})"
                                    else "Scan with any phone camera to connect",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                                )
                            }
                        }
                    }
                }

                wireless.lastError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                wireless.statusMessage?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
            }
        }

        // Send Directly to Peer (user picks real file from storage!)
        LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Send File to Peer", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = peerUrl,
                    onValueChange = { peerUrl = it },
                    label = { Text("Peer URL (http:// or https://)") },
                    placeholder = { Text("http://192.168.1.42:8080") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = peerPin,
                    onValueChange = { peerPin = it.take(6) },
                    label = { Text("PIN (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { pickSendFileLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("wireless_pick_send_file_button")
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = selectedFileForSend?.let { "${it.name} (${formatSize(it.size)})" } ?: "Pick File from Device Storage",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Trust self-signed local HTTPS", fontSize = 12.sp)
                    Switch(checked = trustSelfSigned, onCheckedChange = { trustSelfSigned = it })
                }
                Button(
                    onClick = {
                        selectedFileForSend?.let { file ->
                            viewModel.sendFileOverWireless(peerUrl, file, peerPin, trustSelfSigned)
                        }
                    },
                    enabled = peerUrl.isNotBlank() && selectedFileForSend != null && !wireless.isSendingToPeer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (wireless.isSendingToPeer) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sending...")
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Send Selected File")
                    }
                }
            }
        }

        // Transfer Logs
        Text("Recent Transfers", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        if (wireless.transferLogs.isEmpty()) {
            LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                Text(
                    text = "No transfers yet.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wireless.transferLogs.forEach { TransferLogRow(it) }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun TransferLogRow(entry: TransferLogEntry) {
    val isReceived = entry.direction == TransferDirection.RECEIVED
    val accent = if (isReceived) Color(0xFF4CAF50) else Color(0xFF00B8D4)
    val timeLabel = remember(entry.timestamp) {
        SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(entry.timestamp))
    }
    LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isReceived) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                    contentDescription = if (isReceived) "Received" else "Sent",
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.fileName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${if (isReceived) "From" else "To"} ${entry.peerAddress} · ${formatSize(entry.sizeBytes)} · $timeLabel",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = entry.protocol,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}
