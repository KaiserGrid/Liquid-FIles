package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.StorageBreakdown
import com.example.data.model.StorageBucket
import com.example.data.model.StorageCategoryStat
import com.example.ui.screens.formatSize
import kotlin.math.roundToInt

fun bucketColor(bucket: StorageBucket): Color = when (bucket) {
    StorageBucket.VIDEOS -> Color(0xFFB388FF)
    StorageBucket.IMAGES -> Color(0xFF00B8D4)
    StorageBucket.AUDIO -> Color(0xFFFF4081)
    StorageBucket.DOCUMENTS -> Color(0xFF4CAF50)
    StorageBucket.APPS -> Color(0xFFFF9800)
    StorageBucket.ARCHIVES -> Color(0xFF5C6BC0)
    StorageBucket.OTHERS -> Color(0xFF78909C)
}

fun bucketIcon(bucket: StorageBucket): ImageVector = when (bucket) {
    StorageBucket.VIDEOS -> Icons.Default.VideoFile
    StorageBucket.IMAGES -> Icons.Default.Image
    StorageBucket.AUDIO -> Icons.Default.AudioFile
    StorageBucket.DOCUMENTS -> Icons.Default.Description
    StorageBucket.APPS -> Icons.Default.Android
    StorageBucket.ARCHIVES -> Icons.Default.FolderZip
    StorageBucket.OTHERS -> Icons.Default.PieChart
}

@Composable
fun StorageBreakdownCard(
    breakdown: StorageBreakdown,
    onDrillDownBucket: (StorageBucket) -> Unit,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier,
    indexStatusText: String? = null,
    isIndexing: Boolean = false
) {
    var selectedBucket by remember { mutableStateOf<StorageBucket?>(null) }
    val sweepProgress = remember { Animatable(0f) }

    LaunchedEffect(breakdown.categories, breakdown.indexedUserBytes) {
        sweepProgress.snapTo(0f)
        sweepProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
        )
    }

    val activeStat: StorageCategoryStat? = remember(selectedBucket, breakdown.categories) {
        selectedBucket?.let { bucket -> breakdown.categories.find { it.bucket == bucket } }
    }

    val activeColor = activeStat?.let { bucketColor(it.bucket) } ?: MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.background.red < 0.2f

    LiquidCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("storage_breakdown_card"),
        cornerRadius = 26.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            activeColor.copy(alpha = if (isDark) 0.14f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(220f, 220f),
                        radius = 480f
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.storage_breakdown_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (breakdown.totalBytes > 0L) {
                                    "${formatSize(breakdown.usedBytes)} used of ${formatSize(breakdown.totalBytes)}"
                                } else {
                                    "Tap refresh to scan device storage"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefreshClick,
                        modifier = Modifier.testTag("storage_rescan_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.storage_rescan),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (!indexStatusText.isNullOrBlank() || isIndexing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isIndexing) Color(0xFFFFB74D) else Color(0xFF4CAF50))
                        )
                        Text(
                            text = if (isIndexing) "Syncing SQLite index in background..." else indexStatusText.orEmpty(),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Donut Chart + Interactive Center Readout
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.1f else 0.08f)
                    val categories = breakdown.categories

                    val chartDesc = buildString {
                        append("Storage usage chart: ")
                        append("${(breakdown.usedFraction * 100f).roundToInt()} percent used, ")
                        append("${formatSize(breakdown.freeBytes)} free. ")
                        categories.filter { it.bytes > 0L }.forEach { stat ->
                            append("${stat.label} ${formatSize(stat.bytes)}. ")
                        }
                    }
                    Canvas(
                        modifier = Modifier
                            .size(164.dp)
                            .semantics { contentDescription = chartDesc }
                            .testTag("storage_donut_chart")
                    ) {
                        val baseStroke = 16.dp.toPx()
                        val expandedStroke = 21.dp.toPx()
                        val inset = expandedStroke / 2f + 4.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)

                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = baseStroke, cap = StrokeCap.Round)
                        )

                        val nonZero = categories.filter { it.bytes > 0L }
                        val gapAngle = if (nonZero.size > 1) 5f else 0f
                        val totalAvailable = (360f - gapAngle * nonZero.size).coerceAtLeast(1f)
                        var currentAngle = -90f

                        nonZero.forEach { stat ->
                            val rawSweep = (stat.fraction * totalAvailable) * sweepProgress.value
                            val sweep = rawSweep.coerceAtLeast(2f * sweepProgress.value)
                            val isFocused = selectedBucket == null || selectedBucket == stat.bucket
                            val isSelected = selectedBucket == stat.bucket
                            val segColor = bucketColor(stat.bucket).copy(alpha = if (isFocused) 1f else 0.28f)
                            val strokeW = if (isSelected) expandedStroke else baseStroke

                            drawArc(
                                color = segColor,
                                startAngle = currentAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )

                            currentAngle += sweep + gapAngle
                        }
                    }

                    AnimatedContent(
                        targetState = activeStat,
                        transitionSpec = {
                            (fadeIn(tween(200)) + scaleIn(
                                initialScale = 0.9f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                            )).togetherWith(fadeOut(tween(140)))
                        },
                        label = "donut_center_readout"
                    ) { stat ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    if (stat != null) onDrillDownBucket(stat.bucket)
                                    else selectedBucket = null
                                }
                                .padding(12.dp)
                        ) {
                            if (stat != null) {
                                Icon(
                                    imageVector = bucketIcon(stat.bucket),
                                    contentDescription = stat.label,
                                    tint = bucketColor(stat.bucket),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = formatSize(stat.bytes),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${stat.fileCount} files · Tap to open",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Text(
                                    text = formatSize(breakdown.indexedUserBytes),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${breakdown.allIndexedFiles.size} indexed files",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                )
                                Text(
                                    text = "${formatSize(breakdown.freeBytes)} free",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Segmented Disk Usage Bar (Used vs Free)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.1f else 0.08f))
                            .semantics {
                                contentDescription = "Disk usage bar: ${(breakdown.usedFraction * 100f).roundToInt()} percent used"
                            }
                    ) {
                        val usedWeight = (breakdown.usedFraction * sweepProgress.value).coerceIn(0f, 1f)
                        if (usedWeight > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(usedWeight)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xFFB388FF),
                                                Color(0xFFFF4081),
                                                Color(0xFF00B8D4)
                                            )
                                        )
                                    )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Disk ${(breakdown.usedFraction * 100f).roundToInt()}% used",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                        Text(
                            text = "System & Apps: ${formatSize(breakdown.systemAndAppsBytes)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                        )
                    }
                }

                // Interactive Drill-Down Category Rows (tap row to drill directly into categorized items!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    breakdown.categories.forEach { stat ->
                        StorageCategoryRow(
                            stat = stat,
                            isSelected = selectedBucket == stat.bucket,
                            progress = sweepProgress.value,
                            onRowClick = {
                                selectedBucket = stat.bucket
                                onDrillDownBucket(stat.bucket)
                            }
                        )
                    }
                }

                if (breakdown.isEstimatedBreakdown) {
                    Text(
                        text = "Grant All Files Access above to scan every folder and get complete analyzer totals.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageCategoryRow(
    stat: StorageCategoryStat,
    isSelected: Boolean,
    progress: Float,
    onRowClick: () -> Unit
) {
    val color = bucketColor(stat.bucket)
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.015f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "storage_row_scale"
    )
    val barHeight by animateDpAsState(
        targetValue = if (isSelected) 5.dp else 4.dp,
        label = "storage_bar_height"
    )
    val bgColor = if (isSelected) {
        color.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
    }
    val borderColor = if (isSelected) color.copy(alpha = 0.5f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(12.dp))
            .clickable(onClick = onRowClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("storage_row_${stat.bucket.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = bucketIcon(stat.bucket),
                contentDescription = stat.label,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stat.label} (${stat.fileCount})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${formatSize(stat.bytes)} · ${(stat.fraction * 100f).roundToInt()}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                val fillW = (stat.fraction * progress).coerceIn(0f, 1f)
                if (fillW > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fillW)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color)
                    )
                }
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Drill down ${stat.label}",
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp)
        )
    }
}
