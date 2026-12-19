package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.duplicates.DuplicateFinder
import com.example.data.duplicates.DuplicateGroup
import com.example.data.duplicates.DuplicateMatchMode
import com.example.data.duplicates.DuplicateScanResult
import com.example.data.model.FileItem
import com.example.ui.components.LiquidCard
import kotlinx.coroutines.launch

@Composable
fun DuplicateFinderScreen(
    allIndexedFiles: List<FileItem>,
    onBack: () -> Unit,
    onCleanupToTrash: (List<FileItem>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(DuplicateMatchMode.SMART) }
    var isScanning by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<DuplicateScanResult?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    BackHandler { onBack() }

    fun runScan(targetMode: DuplicateMatchMode) {
        scope.launch {
            isScanning = true
            selectedIds = emptySet()
            val result = DuplicateFinder.scanForDuplicates(
                context = context,
                indexedFiles = allIndexedFiles,
                mode = targetMode
            )
            scanResult = result
            isScanning = false
        }
    }

    LaunchedEffect(mode, allIndexedFiles.size) {
        runScan(mode)
    }

    val allDuplicateItemsMap = remember(scanResult) {
        scanResult?.groups?.flatMap { it.items }?.associateBy { it.id }.orEmpty()
    }
    val selectedSize = remember(selectedIds, allDuplicateItemsMap) {
        selectedIds.sumOf { allDuplicateItemsMap[it]?.size ?: 0L }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            .testTag("duplicates_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column {
                        Text(
                            text = "Duplicate Finder",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = scanResult?.let { "Scanned ${it.scannedFilesCount} file(s)" } ?: "Ready to scan",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f)
                        )
                    }
                }
                IconButton(
                    onClick = { runScan(mode) },
                    enabled = !isScanning,
                    modifier = Modifier.testTag("duplicates_rescan_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan duplicates", tint = MaterialTheme.colorScheme.primary)
                }
            }

            // Match Mode Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DuplicateMatchMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(m.label) },
                        modifier = Modifier.testTag("dup_mode_${m.name.lowercase()}")
                    )
                }
            }

            // Summary Card
            scanResult?.let { result ->
                LiquidCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (result.groups.isEmpty()) "Storage is clean!" else "${result.groups.size} duplicate group(s)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (result.groups.isEmpty()) "No redundant files detected."
                                else "Reclaimable: ${formatSize(result.totalReclaimableBytes)} (${result.totalDuplicateCopies} extra)",
                                fontSize = 12.sp,
                                color = if (result.groups.isEmpty()) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (result.groups.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    // Keep newest copy (index 0 in each sorted group), check all older duplicates
                                    selectedIds = result.groups.flatMap { g -> g.items.drop(1).map { it.id } }.toSet()
                                },
                                modifier = Modifier.testTag("duplicates_auto_select")
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Auto-Select", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            when {
                isScanning -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Scanning sizes, names & MD5 hashes...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
                scanResult?.groups.isNullOrEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(64.dp)
                            )
                            Text(
                                text = "No duplicates found",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Switch match mode above or scan again after merging/receiving new files.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                else -> {
                    val groups = scanResult!!.groups
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = if (selectedIds.isNotEmpty()) 96.dp else 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(groups, key = { it.id }) { group ->
                            DuplicateGroupCard(
                                group = group,
                                selectedIds = selectedIds,
                                onToggleItem = { id ->
                                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Batch Cleanup Bar
        AnimatedVisibility(
            visible = selectedIds.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) {
            Button(
                onClick = {
                    val itemsToClean = selectedIds.mapNotNull { allDuplicateItemsMap[it] }
                    selectedIds = emptySet()
                    onCleanupToTrash(itemsToClean)
                    runScan(mode)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("duplicates_cleanup_button")
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Move ${selectedIds.size} to Trash (${formatSize(selectedSize)})",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedIds: Set<String>,
    onToggleItem: (String) -> Unit
) {
    val badgeColor = if (group.isExactHash) Color(0xFF00E5FF) else Color(0xFFFFB74D)

    LiquidCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dup_group_${group.id}"),
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FileCopy, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = group.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${group.matchReason} · Save ${formatSize(group.reclaimableBytes)}",
                            fontSize = 11.sp,
                            color = badgeColor
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            group.items.forEachIndexed { index, item ->
                val checked = item.id in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleItem(item.id) }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { onToggleItem(item.id) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (index == 0) {
                                Text(
                                    text = "Newest",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF4CAF50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF4CAF50).copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${formatSize(item.size)} · ${item.path}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
