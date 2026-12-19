package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.model.TrashItem
import com.example.ui.components.LiquidCard
import com.example.ui.viewmodel.FileExplorerViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrashBinScreen(
    viewModel: FileExplorerViewModel,
    onBack: () -> Unit
) {
    val trashItems by viewModel.trashFiles.collectAsState()
    var showEmptyConfirm by remember { mutableStateOf(false) }
    var itemToDeleteForever by remember { mutableStateOf<TrashItem?>(null) }
    var itemToShred by remember { mutableStateOf<TrashItem?>(null) }

    BackHandler { onBack() }

    val totalTrashSize = remember(trashItems) { trashItems.sumOf { it.size } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("trash_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column {
                    Text(
                        text = "Trash Bin",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${trashItems.size} item(s) · ${formatSize(totalTrashSize)}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }

            if (trashItems.isNotEmpty()) {
                Button(
                    onClick = { showEmptyConfirm = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("empty_trash_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = " Empty",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (trashItems.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestoreFromTrash,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Text(
                        text = "Trash Bin is empty",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Deleted files appear here so you can restore or remove them permanently.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(trashItems, key = { it.id }) { item ->
                    TrashItemCard(
                        item = item,
                        onRestore = { viewModel.restoreFromTrash(item) },
                        onShred = { itemToShred = item },
                        onDeleteForever = { itemToDeleteForever = item }
                    )
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Empty Trash Bin?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This permanently deletes all ${trashItems.size} item(s) (${formatSize(totalTrashSize)}). This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        viewModel.emptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("empty_trash_confirm")
                ) {
                    Text("Empty All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text("Cancel") }
            }
        )
    }

    itemToDeleteForever?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDeleteForever = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete permanently?", fontWeight = FontWeight.Bold) },
            text = { Text("\"${item.name}\" will be permanently erased and cannot be restored.") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = item
                        itemToDeleteForever = null
                        viewModel.permanentlyDeleteFromTrash(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("delete_forever_confirm")
                ) {
                    Text("Delete Forever")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDeleteForever = null }) { Text("Cancel") }
            }
        )
    }
    itemToShred?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToShred = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Securely Shred File?", fontWeight = FontWeight.Bold) },
            text = {
                Text("\"${item.name}\" will be overwritten 3 times (zeros, ones, cryptographic random bytes) before removal to prevent recovery.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = item
                        itemToShred = null
                        viewModel.shredFromTrash(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("shred_confirm_button")
                ) {
                    Text("Shred (3-Pass)")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToShred = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TrashItemCard(
    item: TrashItem,
    onRestore: () -> Unit,
    onShred: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val filePreview = remember(item) {
        FileItem(
            id = item.id,
            name = item.name,
            path = item.originalPath,
            size = item.size,
            lastModified = item.lastModified,
            mimeType = item.mimeType,
            isDirectory = item.isDirectory,
            isCloud = item.isCloud,
            cloudId = item.cloudId,
            category = item.category
        )
    }
    val deletedLabel = remember(item.deletedAt) {
        SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).format(Date(item.deletedAt))
    }

    LiquidCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trash_item_${item.id}"),
        cornerRadius = 18.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(getFileColor(filePreview).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = getFileIcon(filePreview),
                    contentDescription = item.name,
                    tint = getFileColor(filePreview),
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${formatSize(item.size)} · Deleted $deletedLabel",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.originalPath,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onRestore,
                modifier = Modifier.testTag("restore_trash_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.RestoreFromTrash,
                    contentDescription = "Restore ${item.name}",
                    tint = Color(0xFF4CAF50)
                )
            }
            IconButton(
                onClick = onShred,
                modifier = Modifier.testTag("shred_trash_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = "Securely shred ${item.name}",
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }
            IconButton(
                onClick = onDeleteForever,
                modifier = Modifier.testTag("delete_forever_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = "Permanently delete ${item.name}",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
