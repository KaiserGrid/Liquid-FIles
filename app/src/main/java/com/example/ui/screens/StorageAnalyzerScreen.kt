package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.FileItem
import com.example.data.model.StorageBreakdown
import com.example.data.model.StorageBucket
import com.example.ui.components.LiquidCard
import com.example.ui.components.bucketColor
import com.example.ui.components.bucketIcon
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class AnalyzerGroupMode(val label: String) {
    FILES("All Files"),
    BY_FOLDER("By Folder"),
    BY_EXTENSION("By Type"),
    LARGE("Large (>10 MB)"),
    RECENT("Recent (7d)")
}

@Composable
fun StorageAnalyzerScreen(
    breakdown: StorageBreakdown,
    initialBucket: StorageBucket?,
    onOpenFile: (FileItem) -> Unit,
    onFileMenu: (FileItem) -> Unit,
    onBack: () -> Unit
) {
    var activeBucket by remember(initialBucket) { mutableStateOf(initialBucket) }
    var groupMode by remember { mutableStateOf(AnalyzerGroupMode.BY_FOLDER) }
    var activeSubFilter by remember { mutableStateOf<String?>(null) }

    BackHandler {
        when {
            activeSubFilter != null -> activeSubFilter = null
            activeBucket != null && initialBucket == null -> activeBucket = null
            else -> onBack()
        }
    }

    val activeStat = remember(activeBucket, breakdown.categories) {
        activeBucket?.let { b -> breakdown.categories.find { it.bucket == b } }
    }

    val bucketFiles = remember(activeStat, breakdown.allIndexedFiles) {
        activeStat?.files ?: breakdown.allIndexedFiles.sortedByDescending { it.size }
    }

    val folderGroups = remember(bucketFiles) {
        bucketFiles.groupBy { item ->
            if (item.path.startsWith("content://")) "Media Library"
            else File(item.path).parentFile?.name?.ifBlank { "Root" } ?: "Root"
        }.entries.sortedByDescending { entry -> entry.value.sumOf { it.size } }
    }

    val extGroups = remember(bucketFiles) {
        bucketFiles.groupBy { item ->
            item.name.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "NO EXT" }
        }.entries.sortedByDescending { entry -> entry.value.sumOf { it.size } }
    }

    val sevenDaysAgo = remember { System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L }
    val displayFiles = remember(bucketFiles, groupMode, activeSubFilter) {
        val base = when {
            activeSubFilter != null && groupMode == AnalyzerGroupMode.BY_FOLDER ->
                bucketFiles.filter {
                    val parent = if (it.path.startsWith("content://")) "Media Library" else File(it.path).parentFile?.name?.ifBlank { "Root" } ?: "Root"
                    parent == activeSubFilter
                }
            activeSubFilter != null && groupMode == AnalyzerGroupMode.BY_EXTENSION ->
                bucketFiles.filter {
                    it.name.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "NO EXT" } == activeSubFilter
                }
            groupMode == AnalyzerGroupMode.LARGE -> bucketFiles.filter { it.size >= 10L * 1024 * 1024 }
            groupMode == AnalyzerGroupMode.RECENT -> bucketFiles.filter { it.lastModified >= sevenDaysAgo }
                .sortedByDescending { it.lastModified }
            else -> bucketFiles
        }
        if (groupMode == AnalyzerGroupMode.RECENT && activeSubFilter == null) base
        else base.sortedByDescending { it.size }
    }

    val headerColor = activeBucket?.let { bucketColor(it) } ?: MaterialTheme.colorScheme.primary
    val totalBucketBytes = activeStat?.bytes ?: breakdown.indexedUserBytes

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header with breadcrumb navigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    when {
                        activeSubFilter != null -> activeSubFilter = null
                        activeBucket != null && initialBucket == null -> activeBucket = null
                        else -> onBack()
                    }
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("analyzer_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        append(activeStat?.label ?: "Storage Analyzer")
                        if (activeSubFilter != null) append(" › $activeSubFilter")
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${displayFiles.size} file(s) · ${formatSize(displayFiles.sumOf { it.size })}" +
                        if (totalBucketBytes > 0L && activeStat != null) " (${(activeStat.fraction * 100f).roundToInt()}% of indexed)" else "",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Category switcher strip (Level 1)
        if (activeSubFilter == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = activeBucket == null,
                    onClick = {
                        activeBucket = null
                        activeSubFilter = null
                    },
                    label = { Text("All (${breakdown.allIndexedFiles.size})", fontSize = 12.sp) }
                )
                breakdown.categories.forEach { stat ->
                    FilterChip(
                        selected = activeBucket == stat.bucket,
                        onClick = {
                            activeBucket = stat.bucket
                            activeSubFilter = null
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = bucketIcon(stat.bucket),
                                contentDescription = null,
                                tint = bucketColor(stat.bucket),
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = { Text("${stat.label} (${stat.fileCount})", fontSize = 12.sp) }
                    )
                }
            }
        }

        // Drill-down mode chips (Level 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnalyzerGroupMode.entries.forEach { mode ->
                FilterChip(
                    selected = groupMode == mode,
                    onClick = {
                        groupMode = mode
                        activeSubFilter = null
                    },
                    label = { Text(mode.label, fontSize = 12.sp) }
                )
            }
        }

        // Content List
        val showingGroups = activeSubFilter == null &&
            (groupMode == AnalyzerGroupMode.BY_FOLDER || groupMode == AnalyzerGroupMode.BY_EXTENSION)

        if (showingGroups) {
            val groups = if (groupMode == AnalyzerGroupMode.BY_FOLDER) folderGroups else extGroups
            if (groups.isEmpty()) {
                EmptyAnalyzerState()
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groups, key = { it.key }) { (groupName, files) ->
                        val groupBytes = files.sumOf { it.size }
                        val share = if (totalBucketBytes > 0L) (groupBytes.toFloat() / totalBucketBytes).coerceIn(0f, 1f) else 0f
                        LiquidCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 12.dp,
                            onClick = { activeSubFilter = groupName }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(headerColor.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (groupMode == AnalyzerGroupMode.BY_FOLDER) {
                                            Icon(
                                                Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = headerColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Text(
                                                text = groupName.take(4),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = headerColor
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = groupName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${files.size} item(s) · ${formatSize(groupBytes)} (${(share * 100f).roundToInt()}%)",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Open $groupName",
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(share)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(headerColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (displayFiles.isEmpty()) {
                EmptyAnalyzerState()
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayFiles, key = { it.id }) { file ->
                        val dateText = remember(file.lastModified) {
                            if (file.lastModified > 0L) {
                                SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(file.lastModified))
                            } else ""
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFile(file) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (file.thumbnailUri != null) {
                                AsyncImage(
                                    model = file.thumbnailUri,
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(getFileColor(file).copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = getFileIcon(file),
                                        contentDescription = file.name,
                                        tint = getFileColor(file),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatSize(file.size)}" + if (dateText.isNotEmpty()) " · $dateText" else "",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onFileMenu(file) }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "File options",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAnalyzerState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "No files found in this category.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f)
        )
    }
}
