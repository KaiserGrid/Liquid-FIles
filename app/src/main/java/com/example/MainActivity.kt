package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.local.AppThemeMode
import com.example.data.local.ThemePreferences
import com.example.data.model.FileItem
import com.example.data.model.StorageBucket
import com.example.data.permissions.StorageAccessStatus
import com.example.data.permissions.StoragePermissionHelper
import com.example.data.repository.ClipboardOp
import com.example.data.text.TextDocumentHelper
import com.example.ui.components.AppLockOverlay
import com.example.ui.components.FilePropertiesBottomSheet
import com.example.ui.components.RenameFileDialog
import com.example.ui.components.SecurityAndSyncSettingsDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.CloudDriveScreen
import com.example.ui.screens.DuplicateFinderScreen
import com.example.ui.screens.FileActionBottomSheet
import com.example.ui.screens.FileBrowserScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NetworkSharesScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.StarredScreen
import com.example.ui.screens.StorageAnalyzerScreen
import com.example.ui.screens.StorageCleanerScreen
import com.example.ui.screens.TextCodeMarkdownViewerScreen
import com.example.ui.screens.TrashBinScreen
import com.example.ui.screens.UniversalFileViewerScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.WirelessTransferScreen
import com.example.ui.theme.LiquidFilesTheme
import com.example.ui.viewmodel.FileExplorerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    companion object {
        const val ACTION_OPEN_SHORTCUT = "com.example.ACTION_OPEN_SHORTCUT"
        const val EXTRA_SHORTCUT_TARGET = "target"
    }

    private val viewModel: FileExplorerViewModel by viewModels()
    private val openCloudTabSignal = mutableStateOf(0)
    private val shortcutRoute = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingViewIntent(intent)
    }

    private fun handleIncomingViewIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_SHORTCUT) {
            shortcutRoute.value = intent.getStringExtra(EXTRA_SHORTCUT_TARGET)
            return
        }
        if (GoogleDriveAuthManager.isOAuthRedirectIntent(intent)) {
            val uri = intent?.data ?: return
            viewModel.onDriveOAuthRedirect(uri)
            openCloudTabSignal.value++
            return
        }
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val item = viewModel.createFileItemFromUri(uri) ?: return
        val resolved = if (item.mimeType.isBlank() || item.mimeType == "*/*" || item.mimeType == "application/octet-stream") {
            val intentMime = intent.type?.takeIf { it.isNotBlank() && it != "*/*" }
            if (intentMime != null) item.copy(mimeType = intentMime) else item
        } else {
            item
        }
        viewModel.openFileInApp(resolved)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingViewIntent(intent)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val themePrefs = remember(context) { ThemePreferences(context.applicationContext) }
            val themeMode by themePrefs.themeMode.collectAsState(initial = AppThemeMode.SYSTEM)
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (themeMode) {
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
                AppThemeMode.SYSTEM -> systemDark
            }
            val themeScope = rememberCoroutineScope()

            val appLockEnabled by viewModel.appLockEnabled.collectAsState()
            val appLockTimeoutMs by viewModel.appLockTimeoutMs.collectAsState()
            val indexTextEnabled by viewModel.indexTextContentEnabled.collectAsState()
            val bgSyncEnabled by viewModel.backgroundSyncEnabled.collectAsState()
            var isAppLocked by remember { mutableStateOf(false) }
            var lastPauseTimeMs by remember { mutableLongStateOf(0L) }

            // Re-check real storage permission & App Lock timeout on resume
            DisposableEffect(lifecycleOwner, appLockEnabled, appLockTimeoutMs) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> lastPauseTimeMs = System.currentTimeMillis()
                        Lifecycle.Event.ON_RESUME -> {
                            viewModel.refreshStoragePermissionAndReload()
                            if (appLockEnabled && viewModel.hasAppPin() && lastPauseTimeMs > 0L) {
                                val elapsed = System.currentTimeMillis() - lastPauseTimeMs
                                if (elapsed >= appLockTimeoutMs) {
                                    isAppLocked = true
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            val mediaPermissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { _ ->
                viewModel.refreshStoragePermissionAndReload()
            }

            var showFirstLaunchPermissionDialog by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                if (themePrefs.appLockEnabled.first() && viewModel.hasAppPin()) {
                    isAppLocked = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                val dismissed = themePrefs.storagePromptDismissed.first()
                if (!dismissed && StoragePermissionHelper.getStatus(context) != StorageAccessStatus.FULL_ACCESS) {
                    showFirstLaunchPermissionDialog = true
                }
            }

            fun requestAllFilesAccess() {
                runCatching {
                    context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
                }.onFailure {
                    runCatching {
                        context.startActivity(StoragePermissionHelper.buildAllFilesFallbackIntent())
                    }.onFailure {
                        mediaPermissionsLauncher.launch(StoragePermissionHelper.runtimePermissionsToRequest())
                    }
                }
            }

            fun requestMediaOnlyAccess() {
                mediaPermissionsLauncher.launch(StoragePermissionHelper.runtimePermissionsToRequest())
            }

            LiquidFilesTheme(darkTheme = isDarkTheme) {
                var currentTab by remember { mutableIntStateOf(0) }
                var showTrashScreen by remember { mutableStateOf(false) }
                var showDuplicatesScreen by remember { mutableStateOf(false) }
                var analyzerBucket by remember { mutableStateOf<StorageBucket?>(null) }
                var showAnalyzerScreen by remember { mutableStateOf(false) }
                var showAboutScreen by remember { mutableStateOf(false) }
                var showVaultScreen by remember { mutableStateOf(false) }
                var showCleanerScreen by remember { mutableStateOf(false) }
                var showNetworkScreen by remember { mutableStateOf(false) }
                var showSecuritySettingsDialog by remember { mutableStateOf(false) }
                var renameTargetFile by remember { mutableStateOf<FileItem?>(null) }

                fun clearOverlays() {
                    showTrashScreen = false
                    showDuplicatesScreen = false
                    showAnalyzerScreen = false
                    showAboutScreen = false
                    showVaultScreen = false
                    showCleanerScreen = false
                    showNetworkScreen = false
                }

                val activeShortcut by shortcutRoute
                LaunchedEffect(activeShortcut) {
                    when (activeShortcut) {
                        "search" -> { clearOverlays(); currentTab = 1; shortcutRoute.value = null }
                        "vault" -> { clearOverlays(); showVaultScreen = true; shortcutRoute.value = null }
                        "wireless" -> { clearOverlays(); currentTab = 4; shortcutRoute.value = null }
                        "cloud" -> { clearOverlays(); currentTab = 2; shortcutRoute.value = null }
                    }
                }

                val cloudSignal by openCloudTabSignal
                LaunchedEffect(cloudSignal) {
                    if (cloudSignal > 0) {
                        clearOverlays()
                        currentTab = 2
                    }
                }
                val state by viewModel.uiState.collectAsState()
                val vaultItems by viewModel.vaultItems.collectAsState()
                val cleanerState by viewModel.cleanerState.collectAsState()
                val networkShares by viewModel.networkShares.collectAsState()
                val networkBrowserState by viewModel.networkState.collectAsState()
                val undoEvent by viewModel.undoEvent.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                val allIndexedFiles = remember(state.storageBreakdown.allIndexedFiles, state.files) {
                    (state.storageBreakdown.allIndexedFiles + state.files).distinctBy { it.id }
                }
                val availablePdfs = remember(allIndexedFiles) {
                    allIndexedFiles.filter { TextDocumentHelper.isPdf(it) }
                }
                val isFullScreenOverlay = state.activePdfFile != null ||
                    state.activeTextFile != null ||
                    state.activeUniversalFile != null

                val hasSubScreenOpen = showTrashScreen || showDuplicatesScreen || showAnalyzerScreen ||
                    showAboutScreen || showVaultScreen || showCleanerScreen || showNetworkScreen

                LaunchedEffect(state.snackbarMessage) {
                    val message = state.snackbarMessage
                    if (message != null) {
                        snackbarHostState.showSnackbar(message)
                        viewModel.consumeSnackbarMessage()
                    }
                }

                LaunchedEffect(undoEvent) {
                    val ev = undoEvent ?: return@LaunchedEffect
                    val result = snackbarHostState.showSnackbar(
                        message = ev.message,
                        actionLabel = ev.actionLabel
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.executeUndo()
                    } else {
                        viewModel.consumeUndoEvent()
                    }
                }

                fun openExternally(file: com.example.data.model.FileItem) {
                    val intent = viewModel.buildOpenExternalIntent(file)
                    if (intent != null) {
                        runCatching {
                            context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
                        }.onFailure {
                            viewModel.showMessage("No app found to open ${file.name}")
                        }
                    } else {
                        viewModel.showMessage("File is not readable from external apps.")
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!isFullScreenOverlay && !isAppLocked) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = !hasSubScreenOpen && currentTab == 0,
                                    onClick = { clearOverlays(); currentTab = 0 },
                                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                                    label = { Text("Home", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                                NavigationBarItem(
                                    selected = !hasSubScreenOpen && currentTab == 1,
                                    onClick = { clearOverlays(); currentTab = 1 },
                                    icon = { Icon(Icons.Default.Folder, contentDescription = "Files") },
                                    label = { Text("Files", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                                NavigationBarItem(
                                    selected = !hasSubScreenOpen && currentTab == 2,
                                    onClick = { clearOverlays(); currentTab = 2 },
                                    icon = { Icon(Icons.Default.Cloud, contentDescription = "Cloud") },
                                    label = { Text("Cloud", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                                NavigationBarItem(
                                    selected = !hasSubScreenOpen && currentTab == 3,
                                    onClick = { clearOverlays(); currentTab = 3 },
                                    icon = { Icon(Icons.Default.Star, contentDescription = "Starred") },
                                    label = { Text("Starred", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                                NavigationBarItem(
                                    selected = !hasSubScreenOpen && currentTab == 4,
                                    onClick = { clearOverlays(); currentTab = 4 },
                                    icon = { Icon(Icons.Default.WifiTethering, contentDescription = "Transfer") },
                                    label = { Text("Transfer", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                        when {
                            state.activePdfFile != null -> {
                                PdfViewerScreen(
                                    initialFile = state.activePdfFile!!,
                                    availablePdfs = availablePdfs,
                                    onBack = { viewModel.closePdfViewer() },
                                    onPdfCreated = { created, msg -> viewModel.onPdfToolCreated(created, msg) }
                                )
                            }
                            state.activeTextFile != null -> {
                                TextCodeMarkdownViewerScreen(
                                    file = state.activeTextFile!!,
                                    onBack = { viewModel.closeTextViewer() },
                                    onSaved = { msg -> viewModel.onTextDocumentSaved(msg) }
                                )
                            }
                            state.activeUniversalFile != null -> {
                                val currentFile = state.activeUniversalFile!!
                                val mediaSiblings = remember(currentFile.id, allIndexedFiles) {
                                    when {
                                        TextDocumentHelper.isImage(currentFile) ->
                                            allIndexedFiles.filter { !it.isDirectory && TextDocumentHelper.isImage(it) }
                                        TextDocumentHelper.isVideo(currentFile) ->
                                            allIndexedFiles.filter { !it.isDirectory && TextDocumentHelper.isVideo(it) }
                                        TextDocumentHelper.isAudio(currentFile) ->
                                            allIndexedFiles.filter { !it.isDirectory && TextDocumentHelper.isAudio(it) }
                                        else -> emptyList()
                                    }
                                }
                                UniversalFileViewerScreen(
                                    file = currentFile,
                                    siblings = mediaSiblings,
                                    onSelectSibling = { next -> viewModel.openFileInApp(next) },
                                    onBack = { viewModel.closeUniversalViewer() },
                                    onShare = { f ->
                                        val intent = viewModel.buildSingleShareIntent(f)
                                        runCatching { context.startActivity(Intent.createChooser(intent, "Share ${f.name}")) }
                                    },
                                    onOpenExternal = { f -> openExternally(f) },
                                    onMessage = { msg -> viewModel.showMessage(msg) }
                                )
                            }
                            showVaultScreen -> {
                                VaultScreen(
                                    items = vaultItems,
                                    hasAppPin = viewModel.hasAppPin(),
                                    verifyPin = { viewModel.verifyAppPin(it) },
                                    onSetPin = { viewModel.setAppPin(it) },
                                    onImportUri = { viewModel.importUriToVault(it) },
                                    onOpenItem = { viewModel.openVaultItem(it) },
                                    onRestoreItem = { viewModel.restoreVaultItem(it) },
                                    onDeleteItem = { viewModel.deleteVaultItem(it) },
                                    onClearPreviewCache = { viewModel.vaultManager.clearPreviewCache() },
                                    onBack = { showVaultScreen = false }
                                )
                            }
                            showCleanerScreen -> {
                                StorageCleanerScreen(
                                    state = cleanerState,
                                    onRunScan = { viewModel.runCleanerAudit() },
                                    onOpenFile = { viewModel.openFileInApp(it) },
                                    onCleanItems = { viewModel.cleanBucketItems(it) },
                                    onBack = { showCleanerScreen = false }
                                )
                            }
                            showNetworkScreen -> {
                                NetworkSharesScreen(
                                    shares = networkShares,
                                    browserState = networkBrowserState,
                                    onSaveShare = { share, pw -> viewModel.saveNetworkShare(share, pw) },
                                    onDeleteShare = { viewModel.deleteNetworkShare(it) },
                                    onOpenShare = { viewModel.openNetworkShare(it) },
                                    onOpenItem = { viewModel.openNetworkItem(it) },
                                    onNavigateBackInShare = { viewModel.navigateNetworkBack() },
                                    onBack = { showNetworkScreen = false }
                                )
                            }
                            showAboutScreen -> {
                                AboutScreen(onBack = { showAboutScreen = false })
                            }
                            showAnalyzerScreen -> {
                                StorageAnalyzerScreen(
                                    breakdown = state.storageBreakdown,
                                    initialBucket = analyzerBucket,
                                    onOpenFile = { f -> viewModel.openFileInApp(f) },
                                    onFileMenu = { f -> viewModel.setSelectedFileForAction(f) },
                                    onBack = { showAnalyzerScreen = false }
                                )
                            }
                            showTrashScreen -> {
                                TrashBinScreen(viewModel = viewModel, onBack = { showTrashScreen = false })
                            }
                            showDuplicatesScreen -> {
                                DuplicateFinderScreen(
                                    allIndexedFiles = allIndexedFiles,
                                    onBack = { showDuplicatesScreen = false },
                                    onCleanupToTrash = { items -> viewModel.cleanupDuplicatesToTrash(items) }
                                )
                            }
                            else -> {
                                when (currentTab) {
                                    0 -> HomeScreen(
                                        viewModel = viewModel,
                                        onNavigateToCategory = { cat ->
                                            viewModel.setCategory(cat)
                                            currentTab = 1
                                        },
                                        onNavigateToCloud = { currentTab = 2 },
                                        onNavigateToBrowser = { currentTab = 1 },
                                        onNavigateToWireless = { currentTab = 4 },
                                        onNavigateToTrash = { showTrashScreen = true },
                                        onNavigateToDuplicates = { showDuplicatesScreen = true },
                                        onOpenPdfTools = {
                                            val firstPdf = availablePdfs.firstOrNull()
                                            if (firstPdf != null) viewModel.openFileInApp(firstPdf)
                                            else {
                                                viewModel.setCategory(com.example.data.model.FileCategory.DOCUMENTS)
                                                currentTab = 1
                                            }
                                        },
                                        onDrillDownBucket = { bucket ->
                                            analyzerBucket = bucket
                                            showAnalyzerScreen = true
                                        },
                                        onRequestStorageAccess = { requestAllFilesAccess() },
                                        onRequestMediaOnlyAccess = { requestMediaOnlyAccess() },
                                        isDarkTheme = isDarkTheme,
                                        onToggleTheme = {
                                            val next = if (isDarkTheme) AppThemeMode.LIGHT else AppThemeMode.DARK
                                            themeScope.launch { themePrefs.setThemeMode(next) }
                                        },
                                        onNavigateToAbout = { showAboutScreen = true },
                                        onNavigateToVault = { showVaultScreen = true },
                                        onNavigateToCleaner = { showCleanerScreen = true },
                                        onNavigateToNetwork = { showNetworkScreen = true },
                                        onOpenSecuritySettings = { showSecuritySettingsDialog = true }
                                    )
                                    1 -> FileBrowserScreen(
                                        viewModel = viewModel,
                                        onRequestStorageAccess = { requestAllFilesAccess() },
                                        onBackToHome = { currentTab = 0 }
                                    )
                                    2 -> CloudDriveScreen(viewModel = viewModel)
                                    3 -> StarredScreen(viewModel = viewModel)
                                    4 -> WirelessTransferScreen(viewModel = viewModel)
                                }
                            }
                        }
                    }
                }

                // Shared Action Bottom Sheet — EVERY file now has an Open In-App action + Open Externally!
                state.selectedFileForAction?.let { file ->
                    val openLabel = when {
                        TextDocumentHelper.isPdf(file) -> "Open in PDF Suite (Merge · Split · Sign)"
                        TextDocumentHelper.isMarkdown(file) -> "Open Rendered Markdown"
                        TextDocumentHelper.isCode(file) -> "Open Code Viewer"
                        TextDocumentHelper.isTextLike(file) -> "Open Text Viewer"
                        TextDocumentHelper.isImage(file) -> "Open Image Viewer"
                        TextDocumentHelper.isVideo(file) -> "Play Video"
                        TextDocumentHelper.isAudio(file) -> "Play Audio"
                        TextDocumentHelper.isArchive(file) -> "Inspect & Extract Archive"
                        TextDocumentHelper.isApk(file) -> "Inspect APK Package"
                        TextDocumentHelper.isOfficeOoxml(file) -> "Preview Document Text"
                        else -> "Open File Inspector & Hex Viewer"
                    }

                    FileActionBottomSheet(
                        file = file,
                        onDismiss = { viewModel.setSelectedFileForAction(null) },
                        onStarToggle = { viewModel.toggleStar(file) },
                        openLabel = if (file.isDirectory) null else openLabel,
                        onOpenViewer = if (file.isDirectory) null else ({ viewModel.openFileInApp(file) }),
                        onOpenExternal = if (file.isDirectory || file.isCloud) null else ({
                            viewModel.setSelectedFileForAction(null)
                            openExternally(file)
                        }),
                        onShare = {
                            viewModel.setSelectedFileForAction(null)
                            val intent = viewModel.buildSingleShareIntent(file)
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
                            }
                        },
                        onDeleteToTrash = { viewModel.moveFileToTrash(file) },
                        onDetailsClick = { viewModel.openFileProperties(file) },
                        onRename = if (file.isCloud) null else ({
                            viewModel.setSelectedFileForAction(null)
                            renameTargetFile = file
                        }),
                        onCut = if (file.isCloud) null else ({
                            viewModel.setSelectedFileForAction(null)
                            viewModel.setClipboard(ClipboardOp.MOVE, listOf(file))
                        }),
                        onCopy = if (file.isCloud) null else ({
                            viewModel.setSelectedFileForAction(null)
                            viewModel.setClipboard(ClipboardOp.COPY, listOf(file))
                        }),
                        onMoveToVault = if (file.isDirectory || file.isCloud) null else ({
                            viewModel.setSelectedFileForAction(null)
                            viewModel.moveFileToVault(file)
                        })
                    )
                }

                renameTargetFile?.let { target ->
                    RenameFileDialog(
                        item = target,
                        onConfirm = { newName -> viewModel.renameFile(target, newName) },
                        onDismiss = { renameTargetFile = null }
                    )
                }

                if (showSecuritySettingsDialog) {
                    SecurityAndSyncSettingsDialog(
                        appLockEnabled = appLockEnabled,
                        appLockTimeoutMs = appLockTimeoutMs,
                        hasAppPin = viewModel.hasAppPin(),
                        indexTextContentEnabled = indexTextEnabled,
                        backgroundSyncEnabled = bgSyncEnabled,
                        onToggleAppLock = { viewModel.setAppLockEnabled(it) },
                        onTimeoutChange = { viewModel.setAppLockTimeoutMs(it) },
                        onSetPin = { viewModel.setAppPin(it) },
                        onToggleIndexText = { viewModel.setIndexTextContentEnabled(it) },
                        onToggleBackgroundSync = { viewModel.setBackgroundSyncEnabled(it) },
                        onDismiss = { showSecuritySettingsDialog = false }
                    )
                }

                state.propertiesFile?.let { file ->
                    FilePropertiesBottomSheet(
                        file = file,
                        properties = state.fileProperties,
                        isLoading = state.isLoadingProperties,
                        onDismiss = { viewModel.closeFileProperties() }
                    )
                }

                if (showFirstLaunchPermissionDialog) {
                    AlertDialog(
                        onDismissRequest = {
                            showFirstLaunchPermissionDialog = false
                            themeScope.launch { themePrefs.setStoragePromptDismissed(true) }
                        },
                        title = { Text("Allow Storage Access") },
                        text = {
                            Text(
                                "Liquid Files needs access to your device storage so it can browse folders, calculate accurate category analytics, run quick filters, and open your files."
                            )
                        },
                        confirmButton = {
                            Button(onClick = {
                                showFirstLaunchPermissionDialog = false
                                themeScope.launch { themePrefs.setStoragePromptDismissed(true) }
                                requestAllFilesAccess()
                            }) { Text("Grant All Files Access") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showFirstLaunchPermissionDialog = false
                                themeScope.launch { themePrefs.setStoragePromptDismissed(true) }
                                requestMediaOnlyAccess()
                            }) { Text("Media Only") }
                        }
                    )
                }

                if (isAppLocked) {
                    AppLockOverlay(
                        verifyPin = { viewModel.verifyAppPin(it) },
                        onUnlocked = { isAppLocked = false }
                    )
                }
            }
        }
    }
}
