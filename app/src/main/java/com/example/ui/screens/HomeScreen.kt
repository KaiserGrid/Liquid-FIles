package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Security
import com.example.BuildConfig
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageBucket
import com.example.data.permissions.StorageAccessStatus
import com.example.ui.components.LiquidCard
import com.example.ui.components.StorageBreakdownCard
import com.example.ui.viewmodel.FileExplorerViewModel
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: FileExplorerViewModel,
    onNavigateToCategory: (FileCategory) -> Unit,
    onNavigateToCloud: () -> Unit,
    onNavigateToBrowser: () -> Unit,
    onNavigateToWireless: () -> Unit = {},
    onNavigateToTrash: () -> Unit = {},
    onNavigateToDuplicates: () -> Unit = {},
    onOpenPdfTools: () -> Unit = {},
    onDrillDownBucket: (StorageBucket) -> Unit = {},
    onRequestStorageAccess: () -> Unit = {},
    onRequestMediaOnlyAccess: () -> Unit = {},
    isDarkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToVault: () -> Unit = {},
    onNavigateToCleaner: () -> Unit = {},
    onNavigateToNetwork: () -> Unit = {},
    onOpenSecuritySettings: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val starred by viewModel.starredFiles.collectAsState()
    val trashItems by viewModel.trashFiles.collectAsState()
    val wireless by viewModel.wirelessState.collectAsState()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Liquid Files",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Lightning Fast & Secure Explorer",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = if (isDarkTheme) "Switch to Light Theme" else "Switch to Dark Theme",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onNavigateToCloud,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("home_cloud_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = "Cloud Drive",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onOpenSecuritySettings,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("home_security_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Security & Sync Settings",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onNavigateToAbout,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("home_about_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "About",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Search Bar Shortcut
        LiquidCard(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("home_search_shortcut"),
            cornerRadius = 16.dp,
            onClick = {
                viewModel.setCategory(FileCategory.ALL)
                onNavigateToBrowser()
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Instant fuzzy search across all files...",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                    fontSize = 14.sp
                )
            }
        }

        // Prompt for real device storage access when not granted yet
        if (state.storageAccessStatus != StorageAccessStatus.FULL_ACCESS) {
            LiquidCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_storage_permission_card"),
                cornerRadius = 18.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.storageAccessStatus == StorageAccessStatus.MEDIA_ONLY)
                                    "Limited Storage Access (Media Only)"
                                else "Allow Device Storage Access",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Required to browse folders, analyze real disk usage, and open your files.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRequestStorageAccess,
                            modifier = Modifier.weight(1f).testTag("home_grant_all_files_button")
                        ) {
                            Text("All Files Access", fontSize = 12.sp)
                        }
                        if (state.storageAccessStatus == StorageAccessStatus.NONE) {
                            OutlinedButton(
                                onClick = onRequestMediaOnlyAccess,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Media Only", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Liquid Glass Storage Breakdown Visualizer Chart (tap any row to drill down!)
        StorageBreakdownCard(
            breakdown = state.storageBreakdown,
            onDrillDownBucket = onDrillDownBucket,
            onRefreshClick = { viewModel.refreshStorageBreakdown(forceFullScan = true) },
            indexStatusText = state.indexStatusText,
            isIndexing = state.isIndexing
        )

        // Quick Tools: Wireless HTTP/HTTPS Transfer & Trash Bin
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_wireless_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToWireless
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF00E5FF).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = "Wireless Transfer",
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Wireless",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = if (wireless.isRunning) "${wireless.protocol.name} Live" else "HTTP / HTTPS",
                            fontSize = 11.sp,
                            color = if (wireless.isRunning) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                }
            }

            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_trash_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToTrash
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Trash Bin",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Trash Bin",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = if (trashItems.isEmpty()) "Empty" else "${trashItems.size} item(s)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Second Quick Tools Row: Smart Duplicate Finder & PDF Tools
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_duplicates_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToDuplicates
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFB74D).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileCopy,
                            contentDescription = "Duplicate Finder",
                            tint = Color(0xFFFFB74D),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Duplicates",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "Hash & Name Scan",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                }
            }

            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_pdf_tools_card"),
                cornerRadius = 18.dp,
                onClick = onOpenPdfTools
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF5252).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = "PDF Tools",
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "PDF Suite",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "Merge · Split · Sign",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Third Quick Tools Row: Encrypted Safe Vault, Storage Cleaner & Risk Audit, LAN Shares
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_vault_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToVault
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.EnhancedEncryption,
                        contentDescription = "Safe Vault",
                        tint = Color(0xFF7C4DFF),
                        modifier = Modifier.size(22.dp)
                    )
                    Text("Safe Vault", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_cleaner_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToCleaner
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.CleaningServices,
                        contentDescription = "Cleaner & Risk Audit",
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(22.dp)
                    )
                    Text("Cleaner", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            LiquidCard(
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .testTag("home_network_card"),
                cornerRadius = 18.dp,
                onClick = onNavigateToNetwork
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.Lan,
                        contentDescription = "LAN & NAS Shares",
                        tint = Color(0xFF00BCD4),
                        modifier = Modifier.size(22.dp)
                    )
                    Text("LAN Shares", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Categories Grid
        Text(
            text = "Categories",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Images",
                icon = Icons.Default.Image,
                color = Color(0xFF00E5FF)
            ) {
                onNavigateToCategory(FileCategory.IMAGES)
            }
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Videos",
                icon = Icons.Default.VideoFile,
                color = Color(0xFFB388FF)
            ) {
                onNavigateToCategory(FileCategory.VIDEOS)
            }
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Audio",
                icon = Icons.Default.AudioFile,
                color = Color(0xFFFF4081)
            ) {
                onNavigateToCategory(FileCategory.AUDIO)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Documents",
                icon = Icons.Default.Description,
                color = Color(0xFF4CAF50)
            ) {
                onNavigateToCategory(FileCategory.DOCUMENTS)
            }
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Apps",
                icon = Icons.Default.Android,
                color = Color(0xFFFF9800)
            ) {
                onNavigateToCategory(FileCategory.APPS)
            }
            CategoryChip(
                modifier = Modifier.weight(1f),
                title = "Archives",
                icon = Icons.Default.FolderZip,
                color = Color(0xFF00BCD4)
            ) {
                onNavigateToCategory(FileCategory.ARCHIVES)
            }
        }

        if (starred.isNotEmpty()) {
            Text(
                text = "Starred Files",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(starred) { file ->
                    StarredItemCard(file = file) {
                        if (file.isDirectory) {
                            viewModel.setSelectedFileForAction(file)
                        } else {
                            viewModel.openFileInApp(file)
                        }
                    }
                }
            }
        }

        // About & Developer Profile card
        LiquidCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_about_card"),
            cornerRadius = 18.dp,
            onClick = onNavigateToAbout
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "About",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "About Liquid Files",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} · Rokala Krishna (@KaiserGrid)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun CategoryChip(
    modifier: Modifier = Modifier,
    title: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    LiquidCard(
        modifier = modifier
            .height(85.dp)
            .testTag("category_chip_${title.lowercase()}"),
        cornerRadius = 16.dp,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = color, modifier = Modifier.size(20.dp))
            }
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StarredItemCard(file: FileItem, onClick: () -> Unit) {
    LiquidCard(
        modifier = Modifier
            .width(140.dp)
            .height(100.dp),
        cornerRadius = 16.dp,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = if (file.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column {
                Text(
                    text = file.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = formatSize(file.size),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
        }
    }
}

fun formatSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt().coerceAtMost(units.lastIndex)
    return String.format(Locale.getDefault(), "%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
