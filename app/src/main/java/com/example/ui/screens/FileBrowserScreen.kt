package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.BrowserLayoutMode
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SortBy
import com.example.data.permissions.StorageAccessStatus
import com.example.data.repository.ClipboardOp
import com.example.ui.components.BatchDeleteDialog
import com.example.ui.components.BatchRegexRenameDialog
import com.example.ui.components.BatchZipDialog
import com.example.ui.components.CreateAdvancedArchiveDialog
import com.example.ui.components.CreateFolderOrFileDialog
import com.example.ui.components.LiquidCard
import com.example.ui.components.MultiSelectFloatingBar
import com.example.ui.viewmodel.FileExplorerViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    viewModel: FileExplorerViewModel,
    onRequestStorageAccess: () -> Unit = {},
    onBackToHome: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val dualPane by viewModel.dualPaneState.collectAsState()
    val filteredFiles = remember(
        state.files,
        state.filteredDeviceFiles,
        state.selectedCategory,
        state.searchQuery,
        state.sortBy,
        state.isAscending
    ) {
        viewModel.getFilteredAndSortedFiles()
    }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showAdvancedArchiveDialog by remember { mutableStateOf(false) }
    var showZipDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val mountVolumeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "External Volume"
            viewModel.mountSafVolume(treeUri, label, "SD_CARD")
        }
    }

    val selectedFiles = remember(state.selectedFileIds, state.files, state.filteredDeviceFiles, state.selectedCategory, state.searchQuery) {
        viewModel.getSelectedFiles()
    }
    val selectedTotalSize = remember(selectedFiles) { selectedFiles.sumOf { it.size } }
    val allVisibleSelected = remember(filteredFiles, state.selectedFileIds) {
        filteredFiles.isNotEmpty() && filteredFiles.all { it.id in state.selectedFileIds }
    }

    val isFilterActive = state.selectedCategory != FileCategory.ALL || state.searchQuery.isNotBlank()

    BackHandler {
        if (!viewModel.navigateBack()) onBackToHome()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedContent(
                targetState = state.isSelectionMode,
                transitionSpec = {
                    (fadeIn() + scaleIn(initialScale = 0.96f))
                        .togetherWith(fadeOut() + scaleOut(targetScale = 0.96f))
                },
                label = "browser_header_transition"
            ) { selectionMode ->
                if (selectionMode) {
                    SelectionHeaderBar(
                        selectedCount = state.selectedFileIds.size,
                        formattedSize = formatSize(selectedTotalSize),
                        allSelected = allVisibleSelected,
                        onClose = { viewModel.exitSelectionMode() },
                        onToggleSelectAll = { viewModel.selectAllVisible() },
                        onCut = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.setClipboard(ClipboardOp.MOVE, selectedFiles)
                        },
                        onCopy = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.setClipboard(ClipboardOp.COPY, selectedFiles)
                        },
                        onBatchRename = { showBatchRenameDialog = true },
                        onEncryptedArchive = { showAdvancedArchiveDialog = true }
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (!viewModel.navigateBack()) onBackToHome() },
                            modifier = Modifier.testTag("browser_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_search_input"),
                            placeholder = { Text("Search all files...", fontSize = 13.sp, maxLines = 1) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            singleLine = true
                        )
                        IconButton(
                            onClick = { viewModel.toggleViewMode() },
                            modifier = Modifier.testTag("browser_view_toggle")
                        ) {
                            Icon(
                                imageVector = if (state.layoutMode == BrowserLayoutMode.SMALL_GRID)
                                    Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                contentDescription = if (state.layoutMode == BrowserLayoutMode.SMALL_GRID)
                                    "Switch to compact list" else "Switch to small grid",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.testTag("browser_sort_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", tint = MaterialTheme.colorScheme.primary)
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                DropdownMenuItem(text = { Text("Name") }, onClick = { viewModel.setSortBy(SortBy.NAME); showSortMenu = false })
                                DropdownMenuItem(text = { Text("Date modified") }, onClick = { viewModel.setSortBy(SortBy.DATE); showSortMenu = false })
                                DropdownMenuItem(text = { Text("Size") }, onClick = { viewModel.setSortBy(SortBy.SIZE); showSortMenu = false })
                                DropdownMenuItem(text = { Text("Type") }, onClick = { viewModel.setSortBy(SortBy.TYPE); showSortMenu = false })
                            }
                        }
                    }
                }
            }

            // Multi-Tab Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(dualPane.tabs, key = { it.id }) { tab ->
                    val isActive = tab.id == dualPane.activeTabId
                    FilterChip(
                        selected = isActive,
                        onClick = { viewModel.switchBrowserTab(tab.id) },
                        label = {
                            Text(tab.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingIcon = if (dualPane.tabs.size > 1) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close tab ${tab.label}",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { viewModel.closeBrowserTab(tab.id) }
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("browser_tab_${tab.id}")
                    )
                }
                item {
                    IconButton(
                        onClick = { viewModel.addBrowserTab() },
                        modifier = Modifier.testTag("browser_add_tab_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New tab", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Mounted Volumes (Internal, SD Card, USB OTG via SAF)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(dualPane.mountedVolumes, key = { it.pathOrUri }) { vol ->
                    val isCurrent = state.currentPath.startsWith(vol.pathOrUri)
                    FilterChip(
                        selected = isCurrent,
                        onClick = { viewModel.openVolume(vol.pathOrUri) },
                        leadingIcon = { Icon(Icons.Default.SdStorage, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = {
                            val freeTxt = if (vol.freeBytes > 0L) " (${formatSize(vol.freeBytes)} free)" else ""
                            Text("${vol.label}$freeTxt", fontSize = 11.sp, maxLines = 1)
                        }
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = { mountVolumeLauncher.launch(null) },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("Mount SD/USB", fontSize = 11.sp) },
                        modifier = Modifier.testTag("browser_mount_volume_chip")
                    )
                }
            }

            // Clipboard Paste Banner
            dualPane.clipboard?.let { clip ->
                LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (clip.operation == ClipboardOp.MOVE) Icons.Default.ContentCut else Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${if (clip.operation == ClipboardOp.MOVE) "Cut" else "Copied"} ${clip.items.size} item(s)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.pasteClipboard(state.currentPath)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("browser_paste_button")
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Paste", fontSize = 11.sp)
                        }
                        IconButton(onClick = { viewModel.clearClipboard() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear clipboard", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Quick Filter Chips — now scan REAL device storage recursively!
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val categories = listOf(
                    FileCategory.ALL to "All",
                    FileCategory.IMAGES to "Images",
                    FileCategory.VIDEOS to "Videos",
                    FileCategory.AUDIO to "Audio",
                    FileCategory.DOCUMENTS to "Docs",
                    FileCategory.APPS to "Apps",
                    FileCategory.ARCHIVES to "Archives"
                )
                items(categories) { (cat, label) ->
                    FilterChip(
                        selected = state.selectedCategory == cat,
                        onClick = { viewModel.setCategory(cat) },
                        label = { Text(label, fontSize = 12.sp) },
                        modifier = Modifier.testTag("filter_chip_${label.lowercase()}")
                    )
                }
            }

            // Compact Breadcrumbs / Filter Status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isFilterActive) {
                    Text(
                        text = "${filteredFiles.size} matching file(s) across storage",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    state.pathStack.forEachIndexed { idx, p ->
                        val label = if (idx == 0) "Internal Storage" else File(p).name.ifBlank { p }
                        Text(
                            text = if (idx == 0) label else "› $label",
                            fontSize = 11.sp,
                            fontWeight = if (idx == state.pathStack.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (idx == state.pathStack.lastIndex) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { viewModel.navigateToPathIndex(idx) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (state.isLoading || state.isFilterLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            if (state.storageAccessStatus != StorageAccessStatus.FULL_ACCESS) {
                LiquidCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Grant All Files Access to browse every folder",
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = onRequestStorageAccess, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("Allow", fontSize = 11.sp)
                        }
                    }
                }
            }

            if (!state.isLoading && !state.isFilterLoading && filteredFiles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        Text(
                            text = if (state.storageAccessStatus == StorageAccessStatus.NONE)
                                "Storage permission required to view device files"
                            else "No files found",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center
                        )
                        if (state.storageAccessStatus == StorageAccessStatus.NONE) {
                            Button(onClick = onRequestStorageAccess) {
                                Text("Grant Storage Access")
                            }
                        }
                    }
                }
            } else {
                val bottomPad = if (state.isSelectionMode) 96.dp else 80.dp
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isDualPane = maxWidth >= 600.dp && !isFilterActive
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (state.layoutMode == BrowserLayoutMode.SMALL_GRID) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 104.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = bottomPad),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filteredFiles, key = { it.id }) { file ->
                                        SmallGridFileTile(
                                            file = file,
                                            isSelectionMode = state.isSelectionMode,
                                            isSelected = file.id in state.selectedFileIds,
                                            onClick = {
                                                if (state.isSelectionMode) viewModel.toggleFileSelection(file.id)
                                                else viewModel.openFileInApp(file)
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!state.isSelectionMode) viewModel.enterSelectionMode(file.id)
                                                else viewModel.toggleFileSelection(file.id)
                                            }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(bottom = bottomPad),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filteredFiles, key = { it.id }) { file ->
                                        CompactListFileRow(
                                            file = file,
                                            isSelectionMode = state.isSelectionMode,
                                            isSelected = file.id in state.selectedFileIds,
                                            onClick = {
                                                if (state.isSelectionMode) viewModel.toggleFileSelection(file.id)
                                                else viewModel.openFileInApp(file)
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!state.isSelectionMode) viewModel.enterSelectionMode(file.id)
                                                else viewModel.toggleFileSelection(file.id)
                                            },
                                            onMenuClick = { viewModel.setSelectedFileForAction(file) }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                                    }
                                }
                            }
                        }

                        if (isDualPane) {
                            VerticalDivider(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 8.dp),
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f)
                            )
                            Column(modifier = Modifier.weight(0.9f).fillMaxHeight()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = File(dualPane.secondaryPath).name.ifBlank { "Pane 2" },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (dualPane.clipboard != null) {
                                        Button(
                                            onClick = { viewModel.pasteClipboard(dualPane.secondaryPath) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Paste Here", fontSize = 10.sp)
                                        }
                                    }
                                    val parent = File(dualPane.secondaryPath).parent
                                    if (parent != null) {
                                        IconButton(onClick = { viewModel.loadSecondaryFiles(parent) }) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up folder", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                if (dualPane.isSecondaryLoading) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                                }
                                LazyColumn(contentPadding = PaddingValues(bottom = bottomPad), modifier = Modifier.fillMaxSize()) {
                                    items(dualPane.secondaryFiles, key = { "p2_${it.id}" }) { file ->
                                        CompactListFileRow(
                                            file = file,
                                            isSelectionMode = false,
                                            isSelected = false,
                                            onClick = {
                                                if (file.isDirectory) viewModel.loadSecondaryFiles(file.path)
                                                else viewModel.openFileInApp(file)
                                            },
                                            onLongClick = {},
                                            onMenuClick = { viewModel.setSelectedFileForAction(file) }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Create New Folder / File FAB
        if (!state.isSelectionMode && !isFilterActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                FloatingActionButton(
                    onClick = { showCreateMenu = true },
                    modifier = Modifier.testTag("browser_create_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Create new folder or file")
                }
                DropdownMenu(expanded = showCreateMenu, onDismissRequest = { showCreateMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("New Folder") },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        onClick = {
                            showCreateMenu = false
                            showCreateFolderDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New File") },
                        leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                        onClick = {
                            showCreateMenu = false
                            showCreateFileDialog = true
                        }
                    )
                }
            }
        }

        MultiSelectFloatingBar(
            visible = state.isSelectionMode,
            selectedCount = state.selectedFileIds.size,
            isProcessing = state.isBatchProcessing,
            onZipClick = { showZipDialog = true },
            onShareClick = {
                viewModel.buildBatchShareIntent()?.let { shareIntent ->
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_chooser_title)))
                    }
                }
            },
            onDeleteClick = { showDeleteDialog = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        )
    }

    if (showCreateFolderDialog) {
        CreateFolderOrFileDialog(
            isFolder = true,
            onConfirm = { name -> viewModel.createNewFolder(name) },
            onDismiss = { showCreateFolderDialog = false }
        )
    }

    if (showCreateFileDialog) {
        CreateFolderOrFileDialog(
            isFolder = false,
            onConfirm = { name -> viewModel.createNewFile(name) },
            onDismiss = { showCreateFileDialog = false }
        )
    }

    if (showBatchRenameDialog) {
        BatchRegexRenameDialog(
            items = selectedFiles,
            previewFn = { list, pat, rep, regex -> viewModel.previewBatchRename(list, pat, rep, regex) },
            onApply = { previews -> viewModel.applyBatchRename(previews) },
            onDismiss = { showBatchRenameDialog = false }
        )
    }

    if (showAdvancedArchiveDialog) {
        CreateAdvancedArchiveDialog(
            defaultName = viewModel.defaultZipArchiveName(),
            count = selectedFiles.size,
            onCreate = { name, format, pw -> viewModel.createAdvancedArchive(selectedFiles, name, format, pw) },
            onDismiss = { showAdvancedArchiveDialog = false }
        )
    }

    if (showZipDialog) {
        BatchZipDialog(
            initialName = viewModel.defaultZipArchiveName(),
            itemCount = selectedFiles.size,
            onDismiss = { showZipDialog = false },
            onConfirm = { name ->
                showZipDialog = false
                viewModel.batchCompressToZip(name)
            }
        )
    }

    if (showDeleteDialog) {
        BatchDeleteDialog(
            itemCount = selectedFiles.size,
            formattedTotalSize = formatSize(selectedTotalSize),
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                viewModel.batchDeleteSelected()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactListFileRow(
    file: FileItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
        label = "compact_row_bg"
    )
    val dateLabel = remember(file.lastModified) {
        if (file.lastModified > 0L) SimpleDateFormat("MMM d, yy", Locale.getDefault()).format(Date(file.lastModified)) else ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("file_row_${file.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!file.isDirectory && file.thumbnailUri != null) {
            AsyncImage(
                model = file.thumbnailUri,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(7.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(getFileColor(file).copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = getFileIcon(file),
                    contentDescription = file.name,
                    tint = getFileColor(file),
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = file.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (file.isStarred) {
                    Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFC107), modifier = Modifier.size(12.dp))
                }
            }
            Text(
                text = buildString {
                    append(if (file.isDirectory) "Folder" else formatSize(file.size))
                    if (dateLabel.isNotEmpty()) append(" · $dateLabel")
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isSelectionMode) {
            SelectionCheckBadge(isSelected = isSelected)
        } else {
            IconButton(onClick = onMenuClick) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Options",
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmallGridFileTile(
    file: FileItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
            .testTag("file_card_${file.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(getFileColor(file).copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            if (!file.isDirectory && file.thumbnailUri != null) {
                AsyncImage(
                    model = file.thumbnailUri,
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = getFileIcon(file),
                    contentDescription = file.name,
                    tint = getFileColor(file),
                    modifier = Modifier.size(28.dp)
                )
            }
            if (isSelectionMode) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(3.dp)) {
                    SelectionCheckBadge(isSelected = isSelected)
                }
            }
        }
        Text(
            text = file.name,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = if (file.isDirectory) "Folder" else formatSize(file.size),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.56f),
            maxLines = 1
        )
    }
}

@Composable
private fun SelectionHeaderBar(
    selectedCount: Int,
    formattedSize: String,
    allSelected: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onCut: () -> Unit = {},
    onCopy: () -> Unit = {},
    onBatchRename: () -> Unit = {},
    onEncryptedArchive: () -> Unit = {}
) {
    LiquidCard(
        modifier = Modifier.fillMaxWidth().testTag("selection_header_bar"),
        cornerRadius = 16.dp,
        borderWidth = 1.25.dp,
        borderBrushOverride = Brush.linearGradient(
            listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Exit selection") }
                Column {
                    Text(stringResource(R.string.selection_count, selectedCount), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCut) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Cut", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onBatchRename) {
                    Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Batch rename", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onEncryptedArchive) {
                    Icon(Icons.Default.Lock, contentDescription = "Encrypted archive", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onToggleSelectAll) {
                    Icon(
                        if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                        contentDescription = if (allSelected) "Clear all" else "Select all",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionCheckBadge(isSelected: Boolean) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
        label = "check_badge_bg"
    )
    Box(
        modifier = Modifier.size(22.dp).clip(CircleShape).background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(visible = isSelected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

// Public reusable row kept for StarredScreen compatibility
@Composable
fun FileListItemRow(
    file: FileItem,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onStarClick: () -> Unit
) {
    CompactListFileRow(
        file = file,
        isSelectionMode = isSelectionMode,
        isSelected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick ?: {},
        onMenuClick = onStarClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionBottomSheet(
    file: FileItem,
    onDismiss: () -> Unit,
    onStarToggle: () -> Unit,
    openLabel: String? = null,
    onOpenViewer: (() -> Unit)? = null,
    onOpenExternal: (() -> Unit)? = null,
    onShare: () -> Unit = onDismiss,
    onDeleteToTrash: () -> Unit = onDismiss,
    onDetailsClick: () -> Unit = onDismiss,
    onRename: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(file.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Size: ${formatSize(file.size)}\nPath: ${file.path}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            if (onOpenViewer != null && openLabel != null) {
                Button(onClick = onOpenViewer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(openLabel, fontWeight = FontWeight.SemiBold)
                }
            }
            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                if (onOpenExternal != null) {
                    ActionIconButton(Icons.AutoMirrored.Filled.OpenInNew, "Open Ext", onClick = onOpenExternal)
                }
                ActionIconButton(Icons.Default.Share, "Share", "sheet_share_button", onShare)
                ActionIconButton(
                    if (file.isStarred) Icons.Default.Star else Icons.Outlined.StarBorder,
                    if (file.isStarred) "Unstar" else "Star",
                    "sheet_star_button"
                ) {
                    onStarToggle()
                    onDismiss()
                }
                ActionIconButton(Icons.Default.Delete, "Trash", "sheet_trash_button", onDeleteToTrash)
                ActionIconButton(Icons.Default.Info, "Details", "sheet_details_button", onDetailsClick)
            }
            if (onRename != null || onCut != null || onCopy != null || onMoveToVault != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    if (onRename != null) {
                        ActionIconButton(Icons.Default.DriveFileRenameOutline, "Rename", "sheet_rename_button", onRename)
                    }
                    if (onCut != null) {
                        ActionIconButton(Icons.Default.ContentCut, "Cut", "sheet_cut_button", onCut)
                    }
                    if (onCopy != null) {
                        ActionIconButton(Icons.Default.ContentCopy, "Copy", "sheet_copy_button", onCopy)
                    }
                    if (onMoveToVault != null) {
                        ActionIconButton(Icons.Default.EnhancedEncryption, "Vault", "sheet_vault_button", onMoveToVault)
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun ActionIconButton(
    icon: ImageVector,
    label: String,
    testTag: String = "",
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

fun getFileIcon(file: FileItem) = when {
    file.isDirectory -> Icons.Default.Folder
    file.name.endsWith(".pdf", true) || file.mimeType == "application/pdf" -> Icons.Default.PictureAsPdf
    file.name.endsWith(".md", true) || file.name.endsWith(".markdown", true) -> Icons.Default.Article
    file.name.substringAfterLast('.', "").lowercase() in setOf("kt", "kts", "java", "py", "js", "ts", "json", "xml", "html", "css", "sql", "yaml", "yml", "sh") -> Icons.Default.Code
    file.mimeType.startsWith("image/") -> Icons.Default.Image
    file.mimeType.startsWith("video/") -> Icons.Default.VideoFile
    file.mimeType.startsWith("audio/") -> Icons.Default.AudioFile
    file.mimeType.contains("pdf") || file.mimeType.contains("document") || file.mimeType.contains("presentation") || file.mimeType.contains("powerpoint") || file.mimeType.startsWith("text/") -> Icons.Default.Description
    file.mimeType.contains("android.package-archive") -> Icons.Default.Android
    file.mimeType.contains("zip") -> Icons.Default.FolderZip
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

fun getFileColor(file: FileItem) = when {
    file.isDirectory -> Color(0xFFFFC107)
    file.name.endsWith(".pdf", true) || file.mimeType == "application/pdf" -> Color(0xFFFF5252)
    file.name.endsWith(".md", true) || file.name.endsWith(".markdown", true) -> Color(0xFF00B8D4)
    file.name.substringAfterLast('.', "").lowercase() in setOf("kt", "kts", "java", "py", "js", "ts", "json", "xml", "html", "css", "sql", "yaml", "yml", "sh") -> Color(0xFF7C4DFF)
    file.mimeType.startsWith("image/") -> Color(0xFF00B8D4)
    file.mimeType.startsWith("video/") -> Color(0xFF9C27B0)
    file.mimeType.startsWith("audio/") -> Color(0xFFFF4081)
    file.mimeType.contains("pdf") || file.mimeType.contains("document") || file.mimeType.contains("presentation") || file.mimeType.contains("powerpoint") || file.mimeType.startsWith("text/") -> Color(0xFF4CAF50)
    file.mimeType.contains("android.package-archive") -> Color(0xFFFF9800)
    file.mimeType.contains("zip") -> Color(0xFF00ACC1)
    else -> Color(0xFF78909C)
}
