package com.example.ui.screens

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.archive.ArchiveEngine
import com.example.data.archive.ArchiveEntryInfo
import com.example.data.model.FileItem
import kotlinx.coroutines.launch
import java.io.File

/**
 * Enhanced archive browser backed by ArchiveEngine supporting AES-256 ZIP,
 * 7z, TAR.GZ, and GZ with password prompts and single-entry extraction.
 */
@Composable
fun EnhancedArchiveViewerContent(file: FileItem, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ArchiveEntryInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isExtracting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var pendingSingleEntry by remember { mutableStateOf<ArchiveEntryInfo?>(null) }
    var password by remember { mutableStateOf("") }

    val destDir = remember(file.name) {
        val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            .takeIf { it.exists() && it.canWrite() }
            ?: File(context.filesDir, "received").apply { mkdirs() }
        File(root, file.name.substringBeforeLast('.').ifBlank { "extracted" })
    }

    LaunchedEffect(file) {
        isLoading = true
        ArchiveEngine.listEntries(context, file)
            .onSuccess { entries = it; errorMsg = null }
            .onFailure { errorMsg = it.message ?: "Unable to read archive." }
        isLoading = false
    }

    val hasEncrypted = remember(entries) { entries.any { it.isEncrypted } }

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "${ArchiveEngine.detectFormat(file.name).name} • ${entries.size} entries",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (hasEncrypted) {
                    Text(
                        "Password-protected archive",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            Button(
                enabled = !isExtracting && entries.isNotEmpty(),
                onClick = {
                    if (hasEncrypted && password.isEmpty()) {
                        pendingSingleEntry = null
                        showPasswordDialog = true
                    } else {
                        scope.launch {
                            isExtracting = true
                            ArchiveEngine.extractAll(context, file, destDir, password.takeIf { it.isNotEmpty() })
                                .onSuccess { count -> onMessage("Extracted $count file(s) to ${destDir.name}") }
                                .onFailure { err -> onMessage("Extract failed: ${err.message}") }
                            isExtracting = false
                        }
                    }
                }
            ) {
                Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isExtracting) "Extracting…" else "Extract All", fontSize = 12.sp)
            }
        }

        when {
            isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            errorMsg != null -> Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(entries) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !entry.isDirectory) {
                                if (entry.isEncrypted && password.isEmpty()) {
                                    pendingSingleEntry = entry
                                    showPasswordDialog = true
                                } else {
                                    scope.launch {
                                        ArchiveEngine.extractSingleEntry(
                                            context, file, entry.name, destDir, password.takeIf { it.isNotEmpty() }
                                        )
                                            .onSuccess { out -> onMessage("Extracted ${out.name} to ${destDir.name}") }
                                            .onFailure { err -> onMessage("Extract failed: ${err.message}") }
                                    }
                                }
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (entry.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (entry.isDirectory) Color(0xFFFFC107) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!entry.isDirectory && entry.size > 0L) {
                                Text(
                                    formatSize(entry.size),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                                )
                            }
                        }
                        if (entry.isEncrypted) {
                            Icon(Icons.Default.Lock, contentDescription = "Encrypted", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                        }
                        if (!entry.isDirectory) {
                            IconButton(
                                onClick = {
                                    if (entry.isEncrypted && password.isEmpty()) {
                                        pendingSingleEntry = entry
                                        showPasswordDialog = true
                                    } else {
                                        scope.launch {
                                            ArchiveEngine.extractSingleEntry(
                                                context, file, entry.name, destDir, password.takeIf { it.isNotEmpty() }
                                            )
                                                .onSuccess { out -> onMessage("Extracted ${out.name}") }
                                                .onFailure { err -> onMessage("Failed: ${err.message}") }
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Extract entry", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f))
                }
            }
        }
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("Archive Password") },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Enter password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPasswordDialog = false
                        val single = pendingSingleEntry
                        scope.launch {
                            isExtracting = true
                            if (single != null) {
                                ArchiveEngine.extractSingleEntry(context, file, single.name, destDir, password)
                                    .onSuccess { onMessage("Extracted ${it.name}") }
                                    .onFailure { onMessage("Extract failed: ${it.message}") }
                            } else {
                                ArchiveEngine.extractAll(context, file, destDir, password)
                                    .onSuccess { onMessage("Extracted $it file(s) to ${destDir.name}") }
                                    .onFailure { onMessage("Extract failed: ${it.message}") }
                            }
                            isExtracting = false
                        }
                    }
                ) {
                    Text("Extract")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) { Text("Cancel") }
            }
        )
    }
}
