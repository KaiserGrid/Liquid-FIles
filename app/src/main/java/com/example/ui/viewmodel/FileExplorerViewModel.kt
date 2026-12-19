package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.archive.ArchiveEngine
import com.example.data.cleaner.StorageCleanerEngine
import com.example.data.cloud.CloudProvider
import com.example.data.cloud.DriveFolderBreadcrumb
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.cloud.GoogleDriveRepository
import com.example.data.cloud.MultiCloudClients
import com.example.data.cloud.MultiCloudConfig
import com.example.data.cloud.SecureTokenStore
import com.example.data.cloud.TransferQueueManager
import com.example.data.local.BrowserLayoutMode
import com.example.data.local.LiquidFilesDatabase
import com.example.data.local.MountedVolumeEntity
import com.example.data.local.NetworkShareEntity
import com.example.data.local.PinnedDriveFileEntity
import com.example.data.local.SyncRuleEntity
import com.example.data.local.ThemePreferences
import com.example.data.local.TransferQueueEntity
import com.example.data.local.VaultItemEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.FileProperties
import com.example.data.model.SortBy
import com.example.data.model.StorageBreakdown
import com.example.data.model.TransferLogEntry
import com.example.data.model.TransferProtocol
import com.example.data.model.TrashItem
import com.example.data.model.WirelessServerState
import com.example.data.network.NetworkShareClients
import com.example.data.permissions.StorageAccessStatus
import com.example.data.permissions.StoragePermissionHelper
import com.example.data.repository.ClipboardOp
import com.example.data.repository.ConflictPolicy
import com.example.data.repository.FileClipboard
import com.example.data.repository.FileOperationsManager
import com.example.data.repository.FileRepository
import com.example.data.repository.RenamePreview
import com.example.data.repository.StorageIndexWatcher
import com.example.data.repository.VolumeManager
import com.example.data.security.VaultManager
import com.example.data.text.TextDocumentHelper
import com.example.data.wireless.WirelessTransferServer
import com.example.data.worker.DriveSyncWorker
import com.example.data.worker.StorageSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class DriveUiState(
    val isConnected: Boolean = false,
    val isBusy: Boolean = false,
    val accountEmail: String? = null,
    val displayName: String? = null,
    val quotaUsedBytes: Long = 0L,
    val quotaLimitBytes: Long = 0L,
    val lastSyncMs: Long = 0L,
    val searchQuery: String = "",
    val breadcrumbs: List<DriveFolderBreadcrumb> = listOf(DriveFolderBreadcrumb("root", "My Drive")),
    val files: List<FileItem> = emptyList(),
    val errorMessage: String? = null,
    val configuredClientId: String = ""
) {
    val currentFolderId: String get() = breadcrumbs.lastOrNull()?.id ?: "root"
}

data class FileExplorerUiState(
    val currentPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val pathStack: List<String> = listOf(Environment.getExternalStorageDirectory().absolutePath),
    val files: List<FileItem> = emptyList(),
    val filteredDeviceFiles: List<FileItem> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: FileCategory = FileCategory.ALL,
    val sortBy: SortBy = SortBy.NAME,
    val isAscending: Boolean = true,
    val layoutMode: BrowserLayoutMode = BrowserLayoutMode.COMPACT_LIST,
    val isLoading: Boolean = false,
    val isFilterLoading: Boolean = false,
    val isBatchProcessing: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedFileIds: Set<String> = emptySet(),
    val selectedFileForAction: FileItem? = null,
    val propertiesFile: FileItem? = null,
    val fileProperties: FileProperties? = null,
    val isLoadingProperties: Boolean = false,
    val activePdfFile: FileItem? = null,
    val activeTextFile: FileItem? = null,
    val activeUniversalFile: FileItem? = null,
    val snackbarMessage: String? = null,
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val storageAccessStatus: StorageAccessStatus = StorageAccessStatus.NONE,
    val isIndexing: Boolean = false,
    val indexStatusText: String = "Loading SQLite cache..."
)

class FileExplorerViewModel(application: Application) : AndroidViewModel(application) {
    private val database = LiquidFilesDatabase.getDatabase(application)
    private val fileDao = database.fileDao()
    private val repository = FileRepository(application, fileDao)
    private val prefs = ThemePreferences(application)
    private val driveRepository = GoogleDriveRepository(application)
    private val secureTokenStore = SecureTokenStore(application)
    val fileOps = FileOperationsManager(application)
    val volumeManager = VolumeManager(application)
    val multiCloudClients = MultiCloudClients(application)
    val networkClients = NetworkShareClients(application)
    val transferQueueManager = TransferQueueManager(application, fileDao, driveRepository)
    val vaultManager = VaultManager(application, fileDao)
    val cleanerEngine = StorageCleanerEngine(fileDao)

    private var driveAccessToken: String? = null
    private var lastKnownAccessStatus: StorageAccessStatus = StoragePermissionHelper.getStatus(application)
    private var indexJobActive = false

    private val _uiState = MutableStateFlow(
        FileExplorerUiState(
            storageAccessStatus = StoragePermissionHelper.getStatus(application)
        )
    )
    val uiState: StateFlow<FileExplorerUiState> = _uiState.asStateFlow()

    private val _driveState = MutableStateFlow(DriveUiState())
    val driveState: StateFlow<DriveUiState> = _driveState.asStateFlow()

    private val _dualPaneState = MutableStateFlow(DualPaneState())
    val dualPaneState: StateFlow<DualPaneState> = _dualPaneState.asStateFlow()

    private val _multiCloudState = MutableStateFlow(MultiCloudUiState())
    val multiCloudState: StateFlow<MultiCloudUiState> = _multiCloudState.asStateFlow()

    private val _networkState = MutableStateFlow(NetworkBrowserState())
    val networkState: StateFlow<NetworkBrowserState> = _networkState.asStateFlow()

    private val _cleanerState = MutableStateFlow(CleanerUiState())
    val cleanerState: StateFlow<CleanerUiState> = _cleanerState.asStateFlow()

    private val _undoEvent = MutableStateFlow<UndoEvent?>(null)
    val undoEvent: StateFlow<UndoEvent?> = _undoEvent.asStateFlow()

    val starredFiles: StateFlow<List<FileItem>> = repository.starredFiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val trashFiles: StateFlow<List<TrashItem>> = repository.trashFiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val networkShares: StateFlow<List<NetworkShareEntity>> = fileDao.observeNetworkShares().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val syncRules: StateFlow<List<SyncRuleEntity>> = fileDao.observeSyncRules().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val transferQueue: StateFlow<List<TransferQueueEntity>> = fileDao.observeTransferQueue().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val vaultItems: StateFlow<List<VaultItemEntity>> = fileDao.observeVaultItems().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val pinnedDriveFiles: StateFlow<List<PinnedDriveFileEntity>> = fileDao.observePinnedDriveFiles().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val appLockEnabled: StateFlow<Boolean> = prefs.appLockEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    val appLockTimeoutMs: StateFlow<Long> = prefs.appLockTimeoutMs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 60_000L
    )

    val indexTextContentEnabled: StateFlow<Boolean> = prefs.indexTextContentEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    val backgroundSyncEnabled: StateFlow<Boolean> = prefs.backgroundSyncEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true
    )

    val wirelessSaveFolderLabel: StateFlow<String?> = prefs.wirelessSaveTreeLabel.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    @Volatile
    private var activeSaveTreeUri: String? = null

    private val storageWatcher = StorageIndexWatcher(
        context = application,
        repository = repository,
        scope = viewModelScope,
        onDirectoryChanged = { changedDir ->
            if (changedDir == _uiState.value.currentPath) {
                loadFiles(changedDir)
            }
        }
    )

    private val wirelessServer = WirelessTransferServer(
        context = application,
        onTransferEvent = { entry -> appendTransferLog(entry) },
        onFileReceived = { receivedFile ->
            viewModelScope.launch {
                runCatching { repository.upsertLocalFileToDb(java.io.File(receivedFile.path)) }
            }
            loadFiles(_uiState.value.currentPath)
        }
    )

    private val _wirelessState = MutableStateFlow(
        WirelessServerState(
            ipAddress = wirelessServer.getLocalIpAddress(),
            port = TransferProtocol.HTTP.defaultPort,
            accessPin = wirelessServer.generatePin(),
            sharedFiles = emptyList()
        )
    )
    val wirelessState: StateFlow<WirelessServerState> = _wirelessState.asStateFlow()

    init {
        wirelessServer.setSharedItemsProvider { _wirelessState.value.sharedFiles }
        wirelessServer.setSaveTreeUriProvider { activeSaveTreeUri }

        viewModelScope.launch {
            prefs.layoutMode.collect { mode ->
                _uiState.update { it.copy(layoutMode = mode) }
            }
        }
        viewModelScope.launch {
            prefs.wirelessSaveTreeUri.collect { uri -> activeSaveTreeUri = uri }
        }
        // 1. Instant reactive read from internal SQLite index (zero disk crawl on launch!)
        viewModelScope.launch {
            repository.indexedFilesFlow.collect { cachedFiles ->
                val breakdown = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    repository.buildStorageBreakdownFromFiles(cachedFiles)
                }
                _uiState.update {
                    it.copy(
                        storageBreakdown = breakdown,
                        storageAccessStatus = StoragePermissionHelper.getStatus(getApplication())
                    )
                }
                val state = _uiState.value
                if (state.selectedCategory != FileCategory.ALL || state.searchQuery.isNotBlank()) {
                    runDeviceWideFilter(state.selectedCategory, state.searchQuery, cachedFiles)
                }
            }
        }

        // 2. Reactive SQLite index metadata readout
        viewModelScope.launch {
            repository.indexMeta.collect { meta ->
                val text = if (meta == null || meta.totalIndexedFiles == 0) {
                    "SQLite index empty · waiting to scan"
                } else {
                    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                    val lastTs = maxOf(meta.lastWatcherEventMs, meta.lastFullScanMs)
                    val timeLabel = if (lastTs > 0L) fmt.format(Date(lastTs)) else "—"
                    "SQLite cache · ${meta.totalIndexedFiles} files · Live watch · $timeLabel"
                }
                _uiState.update { it.copy(indexStatusText = text) }
            }
        }

        viewModelScope.launch {
            val savedClientId = prefs.driveClientId.first()
            val buildConfigClientId = runCatching { BuildConfig.GOOGLE_WEB_CLIENT_ID }.getOrDefault("")
            val effectiveClientId = savedClientId.ifBlank { buildConfigClientId }
            val savedEmail = prefs.driveAccountEmail.first()
            val savedName = prefs.driveDisplayName.first()
            val savedLastSync = prefs.driveLastSyncMs.first()
            _driveState.update {
                it.copy(
                    configuredClientId = effectiveClientId,
                    accountEmail = savedEmail,
                    displayName = savedName,
                    lastSyncMs = savedLastSync
                )
            }
            // Silently restore Drive session if an encrypted refresh token is stored
            if (effectiveClientId.isNotBlank() && !secureTokenStore.getRefreshToken().isNullOrBlank()) {
                val refreshed = GoogleDriveAuthManager.refreshAccessToken(getApplication(), effectiveClientId)
                if (!refreshed.accessToken.isNullOrBlank()) {
                    onDriveTokenReceived(refreshed.accessToken)
                }
            }
        }

        viewModelScope.launch {
            fileDao.observeMountedVolumes().collect { mounted ->
                val vols = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    volumeManager.toVolumeInfoList(mounted)
                }
                _dualPaneState.update { it.copy(mountedVolumes = vols) }
            }
        }
        viewModelScope.launch {
            val enabled = prefs.backgroundSyncEnabled.first()
            StorageSyncWorker.schedule(getApplication(), enabled)
        }

        loadFiles(_uiState.value.currentPath)
        loadSecondaryFiles(_dualPaneState.value.secondaryPath)
        storageWatcher.start()
        syncIndexIfNeeded(forceFullScan = false)
    }

    override fun onCleared() {
        storageWatcher.stop()
        wirelessServer.stop()
        super.onCleared()
    }

    fun refreshStoragePermissionAndReload() {
        val status = StoragePermissionHelper.getStatus(getApplication())
        val upgraded = status.ordinal > lastKnownAccessStatus.ordinal
        lastKnownAccessStatus = status
        _uiState.update { it.copy(storageAccessStatus = status) }
        loadFiles(_uiState.value.currentPath)
        if (upgraded) {
            storageWatcher.restartForPermissionChange()
            syncIndexIfNeeded(forceFullScan = true)
        } else {
            // Lightweight delta check only — never re-crawls all files on resume!
            syncIndexIfNeeded(forceFullScan = false)
        }
    }

    fun loadFiles(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val files = repository.getFilesForPath(path)
            _uiState.update {
                it.copy(
                    currentPath = path,
                    files = files,
                    isLoading = false
                )
            }
            _wirelessState.update {
                it.copy(ipAddress = wirelessServer.getLocalIpAddress())
            }
        }
    }

    fun refreshStorageBreakdown(forceFullScan: Boolean = true) {
        syncIndexIfNeeded(forceFullScan = forceFullScan)
    }

    private fun syncIndexIfNeeded(forceFullScan: Boolean) {
        if (indexJobActive) return
        viewModelScope.launch {
            indexJobActive = true
            try {
                val status = StoragePermissionHelper.getStatus(getApplication())
                val needFull = forceFullScan || repository.shouldRunFullIndex(status)
                if (needFull) {
                    _uiState.update { it.copy(isIndexing = true) }
                    val indexContent = prefs.indexTextContentEnabled.first()
                    repository.performFullIndexToDb(indexTextContent = indexContent)
                } else {
                    // Quick MediaStore delta sync only (milliseconds, no recursive disk crawl!)
                    repository.syncMediaStoreDeltaToDb()
                }
            } finally {
                indexJobActive = false
                _uiState.update { it.copy(isIndexing = false) }
            }
        }
    }

    private fun runDeviceWideFilter(
        category: FileCategory,
        query: String,
        preIndexed: List<FileItem>? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFilterLoading = true) }
            val indexed = preIndexed ?: _uiState.value.storageBreakdown.allIndexedFiles.takeIf { it.isNotEmpty() }
            val results = if (query.isBlank() && category != FileCategory.ALL) {
                repository.getFilesByCategory(category, indexed)
            } else {
                repository.searchAcrossDevice(query, category, indexed)
            }
            _uiState.update {
                it.copy(
                    filteredDeviceFiles = results,
                    isFilterLoading = false
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val cat = _uiState.value.selectedCategory
        if (query.isNotBlank() || cat != FileCategory.ALL) {
            runDeviceWideFilter(cat, query)
        } else {
            _uiState.update { it.copy(filteredDeviceFiles = emptyList(), isFilterLoading = false) }
        }
    }

    fun setCategory(category: FileCategory) {
        _uiState.update {
            it.copy(
                selectedCategory = category,
                isSelectionMode = false,
                selectedFileIds = emptySet()
            )
        }
        val q = _uiState.value.searchQuery
        if (category != FileCategory.ALL || q.isNotBlank()) {
            runDeviceWideFilter(category, q)
        } else {
            _uiState.update { it.copy(filteredDeviceFiles = emptyList(), isFilterLoading = false) }
        }
    }

    fun setSortBy(sortBy: SortBy) {
        _uiState.update {
            val isAsc = if (it.sortBy == sortBy) !it.isAscending else (sortBy == SortBy.NAME || sortBy == SortBy.TYPE)
            it.copy(sortBy = sortBy, isAscending = isAsc)
        }
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.layoutMode == BrowserLayoutMode.COMPACT_LIST) {
            BrowserLayoutMode.SMALL_GRID
        } else {
            BrowserLayoutMode.COMPACT_LIST
        }
        setLayoutMode(next)
    }

    fun setLayoutMode(mode: BrowserLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
        viewModelScope.launch { prefs.setLayoutMode(mode) }
    }

    fun navigateToFolder(folder: FileItem) {
        if (folder.isDirectory && !folder.isCloud) {
            val newStack = _uiState.value.pathStack + folder.path
            _uiState.update {
                it.copy(
                    pathStack = newStack,
                    selectedCategory = FileCategory.ALL,
                    searchQuery = "",
                    isSelectionMode = false,
                    selectedFileIds = emptySet()
                )
            }
            loadFiles(folder.path)
        }
    }

    fun navigateToPathIndex(index: Int) {
        val stack = _uiState.value.pathStack
        if (index in stack.indices) {
            val newStack = stack.take(index + 1)
            val target = newStack.last()
            _uiState.update {
                it.copy(
                    pathStack = newStack,
                    selectedCategory = FileCategory.ALL,
                    searchQuery = "",
                    isSelectionMode = false,
                    selectedFileIds = emptySet()
                )
            }
            loadFiles(target)
        }
    }

    fun navigateBack(): Boolean {
        if (_uiState.value.isSelectionMode) {
            exitSelectionMode()
            return true
        }
        if (_uiState.value.selectedCategory != FileCategory.ALL || _uiState.value.searchQuery.isNotBlank()) {
            _uiState.update {
                it.copy(selectedCategory = FileCategory.ALL, searchQuery = "", filteredDeviceFiles = emptyList())
            }
            return true
        }
        val stack = _uiState.value.pathStack
        if (stack.size > 1) {
            val newStack = stack.dropLast(1)
            val targetPath = newStack.last()
            _uiState.update { it.copy(pathStack = newStack) }
            loadFiles(targetPath)
            return true
        }
        return false
    }

    // --- Universal In-App File Opener ---

    fun openFileInApp(file: FileItem) {
        if (file.isDirectory) {
            if (file.isCloud) openDriveFolder(file) else navigateToFolder(file)
            return
        }
        when {
            TextDocumentHelper.isPdf(file) -> {
                _uiState.update {
                    it.copy(
                        selectedFileForAction = null,
                        activePdfFile = file,
                        activeTextFile = null,
                        activeUniversalFile = null
                    )
                }
            }
            TextDocumentHelper.isTextLike(file) -> {
                _uiState.update {
                    it.copy(
                        selectedFileForAction = null,
                        activeTextFile = file,
                        activePdfFile = null,
                        activeUniversalFile = null
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        selectedFileForAction = null,
                        activeUniversalFile = file,
                        activePdfFile = null,
                        activeTextFile = null
                    )
                }
            }
        }
    }

    fun closePdfViewer() { _uiState.update { it.copy(activePdfFile = null) } }
    fun closeTextViewer() { _uiState.update { it.copy(activeTextFile = null) } }
    fun closeUniversalViewer() { _uiState.update { it.copy(activeUniversalFile = null) } }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun buildOpenExternalIntent(file: FileItem): Intent? = repository.buildOpenWithExternalIntent(file)

    // --- Selection & Batch Operations ---

    fun enterSelectionMode(initialFileId: String? = null) {
        _uiState.update { state ->
            val updated = if (initialFileId != null) state.selectedFileIds + initialFileId else state.selectedFileIds
            state.copy(isSelectionMode = true, selectedFileIds = updated)
        }
    }

    fun toggleFileSelection(fileId: String) {
        _uiState.update { state ->
            val updated = if (fileId in state.selectedFileIds) state.selectedFileIds - fileId else state.selectedFileIds + fileId
            state.copy(isSelectionMode = updated.isNotEmpty() || state.isSelectionMode, selectedFileIds = updated)
        }
    }

    fun selectAllVisible() {
        val visibleIds = getFilteredAndSortedFiles().map { it.id }.toSet()
        _uiState.update { state ->
            val allSelected = visibleIds.isNotEmpty() && state.selectedFileIds.containsAll(visibleIds)
            state.copy(isSelectionMode = true, selectedFileIds = if (allSelected) emptySet() else visibleIds)
        }
    }

    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedFileIds = emptySet()) }
    }

    fun getSelectedFiles(): List<FileItem> {
        val state = _uiState.value
        val source = if (state.selectedCategory != FileCategory.ALL || state.searchQuery.isNotBlank()) {
            state.filteredDeviceFiles
        } else {
            state.files
        }
        return source.filter { it.id in state.selectedFileIds }
    }

    fun defaultZipArchiveName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        return "LiquidArchive_$stamp"
    }

    fun batchCompressToZip(archiveName: String) {
        val selected = getSelectedFiles()
        if (selected.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchProcessing = true) }
            runCatching {
                repository.compressFilesToZip(selected, archiveName, _uiState.value.currentPath)
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isBatchProcessing = false,
                        isSelectionMode = false,
                        selectedFileIds = emptySet(),
                        snackbarMessage = "Created ${result.archiveItem.name} (${result.compressedCount} item(s))"
                    )
                }
                repository.upsertLocalFileToDb(java.io.File(result.archiveItem.path))
                loadFiles(_uiState.value.currentPath)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBatchProcessing = false,
                        snackbarMessage = "Compression failed: ${err.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun batchDeleteSelected() {
        val selected = getSelectedFiles()
        if (selected.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchProcessing = true) }
            runCatching { repository.deleteFiles(selected) }
                .onSuccess { result ->
                    repository.removeFilePathsFromDb(selected.map { it.path })
                    _uiState.update {
                        it.copy(
                            isBatchProcessing = false,
                            isSelectionMode = false,
                            selectedFileIds = emptySet(),
                            snackbarMessage = "Moved ${result.deletedCount} item(s) to Trash Bin"
                        )
                    }
                    loadFiles(_uiState.value.currentPath)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBatchProcessing = false,
                            snackbarMessage = "Delete failed: ${err.localizedMessage ?: "Unknown error"}"
                        )
                    }
                }
        }
    }

    fun moveFileToTrash(file: FileItem) {
        if (file.isCloud && file.cloudId != null) {
            trashDriveFile(file.cloudId, file.name)
            _uiState.update { it.copy(selectedFileForAction = null) }
            return
        }
        viewModelScope.launch {
            runCatching { repository.deleteFiles(listOf(file)) }
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            selectedFileForAction = null,
                            snackbarMessage = if (result.deletedCount > 0) "Moved ${file.name} to Trash Bin"
                            else "Permission denied to delete ${file.name}"
                        )
                    }
                    if (result.deletedCount > 0) repository.removeFilePathsFromDb(listOf(file.path))
                    loadFiles(_uiState.value.currentPath)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = "Delete failed: ${err.localizedMessage ?: "Error"}") }
                }
        }
    }

    fun restoreFromTrash(item: TrashItem) {
        viewModelScope.launch {
            repository.restoreTrashItem(item).onSuccess { msg ->
                _uiState.update { it.copy(snackbarMessage = msg) }
                repository.upsertLocalFileToDb(java.io.File(item.originalPath))
                loadFiles(_uiState.value.currentPath)
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = "Restore failed: ${err.localizedMessage ?: "Error"}") }
            }
        }
    }

    fun permanentlyDeleteFromTrash(item: TrashItem) {
        viewModelScope.launch {
            repository.permanentlyDeleteTrashItem(item).onSuccess { msg ->
                _uiState.update { it.copy(snackbarMessage = msg) }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = "Delete failed: ${err.localizedMessage ?: "Error"}") }
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = repository.emptyTrash()
            _uiState.update { it.copy(snackbarMessage = "Emptied Trash Bin ($count item(s) removed)") }
        }
    }

    fun onPdfToolCreated(createdFile: FileItem, message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
        viewModelScope.launch { repository.upsertLocalFileToDb(java.io.File(createdFile.path)) }
        loadFiles(_uiState.value.currentPath)
    }

    fun onTextDocumentSaved(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
        loadFiles(_uiState.value.currentPath)
        syncIndexIfNeeded(forceFullScan = false)
    }

    fun cleanupDuplicatesToTrash(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.deleteFiles(items) }
                .onSuccess { result ->
                    repository.removeFilePathsFromDb(items.map { it.path })
                    _uiState.update { it.copy(snackbarMessage = "Moved ${result.deletedCount} duplicate(s) to Trash Bin") }
                    loadFiles(_uiState.value.currentPath)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = "Cleanup failed: ${err.localizedMessage ?: "Error"}") }
                }
        }
    }

    fun openFileProperties(file: FileItem) {
        _uiState.update {
            it.copy(
                selectedFileForAction = null,
                propertiesFile = file,
                fileProperties = null,
                isLoadingProperties = true
            )
        }
        viewModelScope.launch {
            val details = repository.inspectFileProperties(file)
            _uiState.update { it.copy(fileProperties = details, isLoadingProperties = false) }
        }
    }

    fun closeFileProperties() {
        _uiState.update { it.copy(propertiesFile = null, fileProperties = null, isLoadingProperties = false) }
    }

    fun buildBatchShareIntent(): Intent? {
        val selected = getSelectedFiles()
        if (selected.isEmpty()) return null
        return repository.buildShareIntent(selected)
    }

    fun buildSingleShareIntent(file: FileItem): Intent = repository.buildShareIntent(listOf(file))

    fun createFileItemFromUri(uri: Uri): FileItem? = repository.createFileItemFromUri(uri)

    // --- Wireless HTTP/HTTPS Transfer Controls ---

    fun addSharedWirelessUri(uri: Uri) {
        val item = repository.createFileItemFromUri(uri) ?: return
        _wirelessState.update { state ->
            if (state.sharedFiles.any { it.id == item.id }) state
            else state.copy(sharedFiles = state.sharedFiles + item)
        }
    }

    fun removeSharedWirelessFile(id: String) {
        _wirelessState.update { state ->
            state.copy(sharedFiles = state.sharedFiles.filterNot { it.id == id })
        }
    }

    fun setWirelessSaveFolder(uri: String, label: String) {
        activeSaveTreeUri = uri
        viewModelScope.launch { prefs.setWirelessSaveFolder(uri, label) }
        showMessage("Wireless receive folder set to $label")
    }

    fun setWirelessProtocol(protocol: TransferProtocol) {
        val wasRunning = _wirelessState.value.isRunning
        _wirelessState.update { it.copy(protocol = protocol, port = protocol.defaultPort, lastError = null) }
        if (wasRunning) startWirelessServer()
    }

    fun setWirelessRequirePin(requirePin: Boolean) {
        val wasRunning = _wirelessState.value.isRunning
        _wirelessState.update { it.copy(requirePin = requirePin) }
        if (wasRunning) startWirelessServer()
    }

    fun regenerateWirelessPin() {
        val newPin = wirelessServer.generatePin()
        val wasRunning = _wirelessState.value.isRunning
        _wirelessState.update { it.copy(accessPin = newPin) }
        if (wasRunning) startWirelessServer()
    }

    fun toggleWirelessServer() {
        if (_wirelessState.value.isRunning) stopWirelessServer() else startWirelessServer()
    }

    private fun startWirelessServer() {
        val current = _wirelessState.value
        val ip = wirelessServer.getLocalIpAddress()
        viewModelScope.launch {
            wirelessServer.start(
                protocol = current.protocol,
                preferredPort = current.port,
                requirePin = current.requirePin,
                pin = current.accessPin
            ).onSuccess { (activeProtocol, activePort) ->
                _wirelessState.update {
                    it.copy(
                        isRunning = true,
                        protocol = activeProtocol,
                        port = activePort,
                        ipAddress = ip,
                        lastError = null,
                        statusMessage = "${activeProtocol.name} server live on port $activePort"
                    )
                }
            }.onFailure { err ->
                _wirelessState.update {
                    it.copy(isRunning = false, lastError = err.localizedMessage ?: "Failed to start server", statusMessage = null)
                }
            }
        }
    }

    private fun stopWirelessServer() {
        wirelessServer.stop()
        _wirelessState.update { it.copy(isRunning = false, statusMessage = "Wireless server stopped") }
    }

    fun sendFileOverWireless(peerUrl: String, fileItem: FileItem, pin: String, trustSelfSignedHttps: Boolean) {
        viewModelScope.launch {
            _wirelessState.update { it.copy(isSendingToPeer = true, lastError = null, statusMessage = "Sending ${fileItem.name}...") }
            wirelessServer.sendFileToPeer(peerUrl, fileItem, pin, trustSelfSignedHttps)
                .onSuccess { message ->
                    _wirelessState.update { it.copy(isSendingToPeer = false, statusMessage = message, lastError = null) }
                    showMessage(message)
                }
                .onFailure { err ->
                    _wirelessState.update { it.copy(isSendingToPeer = false, lastError = err.localizedMessage ?: "Transfer failed", statusMessage = null) }
                }
        }
    }

    private fun appendTransferLog(entry: TransferLogEntry) {
        _wirelessState.update { state ->
            state.copy(transferLogs = (listOf(entry) + state.transferLogs).take(30))
        }
    }

    // --- Real Google Drive Auth, Browse & Sync ---

    fun setDriveBusy(busy: Boolean) {
        _driveState.update { it.copy(isBusy = busy, errorMessage = null) }
    }

    fun onDriveAuthError(message: String) {
        _driveState.update { it.copy(isBusy = false, errorMessage = message) }
    }

    fun saveDriveClientId(clientId: String, clientSecret: String? = null) {
        val trimmed = clientId.trim()
        _driveState.update { it.copy(configuredClientId = trimmed) }
        viewModelScope.launch { prefs.setDriveClientId(trimmed) }
        if (clientSecret != null) {
            secureTokenStore.saveClientSecret(clientSecret)
        }
        showMessage("Google OAuth settings saved")
    }

    fun onDriveOAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            _driveState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = GoogleDriveAuthManager.handleOAuthRedirectUri(getApplication(), uri)
            if (!result.accessToken.isNullOrBlank()) {
                onDriveTokenReceived(result.accessToken)
                showMessage("Google Drive connected")
            } else {
                onDriveAuthError(result.errorMessage ?: "Google Drive sign-in failed.")
            }
        }
    }

    fun onDriveTokenReceived(token: String) {
        driveAccessToken = token
        _driveState.update { it.copy(isConnected = true, isBusy = true, errorMessage = null) }
        syncDriveNow()
    }

    fun syncDriveNow() {
        val token = driveAccessToken
        if (token.isNullOrBlank()) {
            _driveState.update { it.copy(isConnected = false, errorMessage = "Tap \"Authorize Google Drive\" to sign in.") }
            return
        }
        viewModelScope.launch {
            _driveState.update { it.copy(isBusy = true, errorMessage = null) }
            driveRepository.fetchAccountAndQuota(token).onSuccess { info ->
                _driveState.update {
                    it.copy(
                        accountEmail = info.email,
                        displayName = info.displayName,
                        quotaUsedBytes = info.quotaUsedBytes,
                        quotaLimitBytes = info.quotaLimitBytes
                    )
                }
                prefs.setDriveAccount(info.email, info.displayName)
            }
            val cur = _driveState.value
            driveRepository.listFiles(token, cur.currentFolderId, cur.searchQuery)
                .onSuccess { files ->
                    val now = System.currentTimeMillis()
                    prefs.setDriveLastSyncMs(now)
                    _driveState.update { it.copy(files = files, isBusy = false, lastSyncMs = now, errorMessage = null) }
                }
                .onFailure { err ->
                    _driveState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Drive sync failed") }
                }
        }
    }

    fun setDriveSearchQuery(query: String) {
        _driveState.update { it.copy(searchQuery = query) }
        if (driveAccessToken != null) syncDriveNow()
    }

    fun openDriveFolder(folder: FileItem) {
        val id = folder.cloudId ?: return
        _driveState.update {
            it.copy(
                breadcrumbs = it.breadcrumbs + DriveFolderBreadcrumb(id, folder.name),
                searchQuery = ""
            )
        }
        syncDriveNow()
    }

    fun navigateDriveBack() {
        val crumbs = _driveState.value.breadcrumbs
        if (crumbs.size > 1) {
            _driveState.update { it.copy(breadcrumbs = crumbs.dropLast(1)) }
            syncDriveNow()
        }
    }

    fun uploadUriToDrive(uri: Uri) {
        val token = driveAccessToken ?: return
        val parentId = _driveState.value.currentFolderId
        viewModelScope.launch {
            _driveState.update { it.copy(isBusy = true, errorMessage = null) }
            driveRepository.uploadUri(token, uri, parentId)
                .onSuccess { msg ->
                    showMessage(msg)
                    syncDriveNow()
                }
                .onFailure { err ->
                    _driveState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Upload failed") }
                }
        }
    }

    fun createDriveFolder(name: String) {
        val token = driveAccessToken ?: return
        val parentId = _driveState.value.currentFolderId
        viewModelScope.launch {
            _driveState.update { it.copy(isBusy = true, errorMessage = null) }
            driveRepository.createFolder(token, name, parentId)
                .onSuccess { msg ->
                    showMessage(msg)
                    syncDriveNow()
                }
                .onFailure { err ->
                    _driveState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Could not create folder") }
                }
        }
    }

    fun downloadAndOpenDriveFile(item: FileItem) {
        val token = driveAccessToken ?: return
        viewModelScope.launch {
            _driveState.update { it.copy(isBusy = true, errorMessage = null) }
            driveRepository.downloadFile(token, item)
                .onSuccess { downloaded ->
                    val localItem = FileItem(
                        id = downloaded.absolutePath,
                        name = downloaded.name,
                        path = downloaded.absolutePath,
                        size = downloaded.length(),
                        lastModified = downloaded.lastModified(),
                        mimeType = repository.getMimeType(downloaded),
                        isDirectory = false,
                        isCloud = false,
                        category = item.category,
                        thumbnailUri = if (repository.getMimeType(downloaded).startsWith("image/")) downloaded.absolutePath else null
                    )
                    repository.upsertLocalFileToDb(downloaded)
                    _driveState.update { it.copy(isBusy = false) }
                    openFileInApp(localItem)
                }
                .onFailure { err ->
                    _driveState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Download failed") }
                }
        }
    }

    private fun trashDriveFile(cloudId: String, name: String) {
        val token = driveAccessToken ?: return
        viewModelScope.launch {
            driveRepository.trashFile(token, cloudId)
                .onSuccess {
                    showMessage("Moved $name to Drive Trash")
                    syncDriveNow()
                }
                .onFailure { err ->
                    showMessage("Drive delete failed: ${err.localizedMessage ?: "Error"}")
                }
        }
    }

    fun disconnectDrive() {
        driveAccessToken = null
        secureTokenStore.clearTokens()
        viewModelScope.launch { prefs.setDriveAccount(null, null) }
        _driveState.update {
            DriveUiState(configuredClientId = it.configuredClientId)
        }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun setSelectedFileForAction(file: FileItem?) {
        _uiState.update { it.copy(selectedFileForAction = file) }
    }

    fun toggleStar(file: FileItem) {
        viewModelScope.launch {
            repository.toggleStar(file)
            loadFiles(_uiState.value.currentPath)
            val state = _uiState.value
            if (state.selectedCategory != FileCategory.ALL || state.searchQuery.isNotBlank()) {
                runDeviceWideFilter(state.selectedCategory, state.searchQuery)
            }
        }
    }

    fun getFilteredAndSortedFiles(): List<FileItem> {
        val state = _uiState.value
        val source = if (state.selectedCategory != FileCategory.ALL || state.searchQuery.isNotBlank()) {
            state.filteredDeviceFiles
        } else {
            state.files
        }
        return when (state.sortBy) {
            SortBy.NAME -> {
                if (state.isAscending) source.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.getDefault()) }))
                else source.sortedWith(compareBy({ !it.isDirectory }, { "" })).let {
                    source.sortedWith(compareBy<FileItem> { !it.isDirectory }.thenByDescending { it.name.lowercase(Locale.getDefault()) })
                }
            }
            SortBy.DATE -> if (state.isAscending) source.sortedBy { it.lastModified } else source.sortedByDescending { it.lastModified }
            SortBy.SIZE -> if (state.isAscending) source.sortedBy { it.size } else source.sortedByDescending { it.size }
            SortBy.TYPE -> if (state.isAscending) source.sortedBy { it.mimeType } else source.sortedByDescending { it.mimeType }
        }
    }

    // ==================== CORE FILE OPERATIONS & UNDO ====================

    fun consumeUndoEvent() {
        _undoEvent.value = null
    }

    fun executeUndo() {
        val ev = _undoEvent.value ?: return
        _undoEvent.value = null
        viewModelScope.launch { ev.onUndo() }
    }

    fun createNewFolder(name: String) {
        val parent = _uiState.value.currentPath
        if (parent.startsWith("content://")) {
            showMessage("Folder creation inside SAF trees is not supported here.")
            return
        }
        viewModelScope.launch {
            fileOps.createFolder(parent, name)
                .onSuccess {
                    showMessage("Created folder \"${it.name}\"")
                    loadFiles(parent)
                }
                .onFailure { showMessage(it.message ?: "Could not create folder") }
        }
    }

    fun createNewFile(name: String, content: String = "") {
        val parent = _uiState.value.currentPath
        if (parent.startsWith("content://")) {
            showMessage("File creation inside SAF trees is not supported here.")
            return
        }
        viewModelScope.launch {
            fileOps.createFile(parent, name, content)
                .onSuccess { f ->
                    repository.upsertLocalFileToDb(f)
                    showMessage("Created \"${f.name}\"")
                    loadFiles(parent)
                }
                .onFailure { showMessage(it.message ?: "Could not create file") }
        }
    }

    fun renameFile(item: FileItem, newName: String) {
        viewModelScope.launch {
            val oldPath = item.path
            val oldName = item.name
            fileOps.renameSingle(item, newName)
                .onSuccess { dst ->
                    repository.removeFilePathsFromDb(listOf(oldPath))
                    repository.upsertLocalFileToDb(dst)
                    loadFiles(_uiState.value.currentPath)
                    val renamedItem = item.copy(id = dst.absolutePath, path = dst.absolutePath, name = dst.name)
                    _undoEvent.value = UndoEvent("Renamed to \"${dst.name}\"") {
                        fileOps.renameSingle(renamedItem, oldName).onSuccess { restored ->
                            repository.removeFilePathsFromDb(listOf(dst.absolutePath))
                            repository.upsertLocalFileToDb(restored)
                            loadFiles(_uiState.value.currentPath)
                        }
                    }
                }
                .onFailure { showMessage(it.message ?: "Rename failed") }
        }
    }

    fun previewBatchRename(
        items: List<FileItem>,
        pattern: String,
        replacement: String,
        useRegex: Boolean
    ): List<RenamePreview> = fileOps.previewBatchRegexRename(items, pattern, replacement, useRegex)

    fun applyBatchRename(previews: List<RenamePreview>) {
        viewModelScope.launch {
            val res = fileOps.executeBatchRename(previews)
            if (res.movedPairs.isNotEmpty()) {
                repository.removeFilePathsFromDb(res.movedPairs.map { it.first })
                repository.syncPathsBatchToDb(res.movedPairs.map { it.second })
            }
            _uiState.update { it.copy(isSelectionMode = false, selectedFileIds = emptySet(), snackbarMessage = res.message) }
            loadFiles(_uiState.value.currentPath)
        }
    }

    fun setClipboard(operation: ClipboardOp, items: List<FileItem>) {
        if (items.isEmpty()) return
        _dualPaneState.update { it.copy(clipboard = FileClipboard(operation, items)) }
        _uiState.update { it.copy(isSelectionMode = false, selectedFileIds = emptySet()) }
        val verb = if (operation == ClipboardOp.MOVE) "Cut" else "Copied"
        showMessage("$verb ${items.size} item(s). Navigate & tap Paste.")
    }

    fun clearClipboard() {
        _dualPaneState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboard(
        destinationDir: String = _uiState.value.currentPath,
        policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH
    ) {
        val clip = _dualPaneState.value.clipboard ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchProcessing = true) }
            val res = fileOps.pasteItems(clip, destinationDir, policy)
            if (clip.operation == ClipboardOp.MOVE) {
                repository.removeFilePathsFromDb(res.movedPairs.map { it.first })
                _dualPaneState.update { it.copy(clipboard = null) }
            }
            if (res.createdPaths.isNotEmpty()) {
                repository.syncPathsBatchToDb(res.createdPaths)
            }
            _uiState.update { it.copy(isBatchProcessing = false) }
            loadFiles(_uiState.value.currentPath)
            loadSecondaryFiles(_dualPaneState.value.secondaryPath)
            if (clip.operation == ClipboardOp.MOVE && res.movedPairs.isNotEmpty()) {
                _undoEvent.value = UndoEvent(res.message) {
                    res.movedPairs.forEach { (src, dst) ->
                        val f = File(dst)
                        if (f.exists()) f.renameTo(File(src))
                    }
                    repository.syncPathsBatchToDb(res.movedPairs.map { it.first })
                    repository.removeFilePathsFromDb(res.movedPairs.map { it.second })
                    loadFiles(_uiState.value.currentPath)
                    loadSecondaryFiles(_dualPaneState.value.secondaryPath)
                }
            } else {
                showMessage(res.message)
            }
        }
    }

    fun createAdvancedArchive(items: List<FileItem>, archiveName: String, format: String, password: String?) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchProcessing = true) }
            val parent = File(_uiState.value.currentPath).takeIf { it.exists() && it.canWrite() }
                ?: File(getApplication<Application>().filesDir, "archives").apply { mkdirs() }
            val cleanBase = archiveName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { defaultZipArchiveName() }
            val sources = items.mapNotNull { File(it.path).takeIf { f -> f.exists() } }
            val result = if (format == "TAR_GZ") {
                ArchiveEngine.createTarGz(sources, File(parent, "${cleanBase.removeSuffix(".tar.gz")}.tar.gz"))
            } else {
                ArchiveEngine.createEncryptedZip(sources, File(parent, "${cleanBase.removeSuffix(".zip")}.zip"), password)
            }
            result.onSuccess { outFile ->
                repository.upsertLocalFileToDb(outFile)
                _uiState.update { it.copy(isBatchProcessing = false, isSelectionMode = false, selectedFileIds = emptySet()) }
                loadFiles(_uiState.value.currentPath)
                showMessage("Created ${outFile.name}")
            }.onFailure { err ->
                _uiState.update { it.copy(isBatchProcessing = false) }
                showMessage("Archive failed: ${err.message}")
            }
        }
    }

    fun shredFromTrash(item: TrashItem) {
        viewModelScope.launch {
            repository.shredTrashItem(item, fileOps)
                .onSuccess { showMessage(it) }
                .onFailure { showMessage("Shred failed: ${it.message}") }
        }
    }

    // ==================== MULTI-TAB, DUAL-PANE & SAF VOLUMES ====================

    fun addBrowserTab(path: String = Environment.getExternalStorageDirectory().absolutePath) {
        val id = "tab_${UUID.randomUUID().toString().take(6)}"
        val label = File(path).name.ifBlank { "Root" }
        val newTab = BrowserTab(id = id, label = label, path = path)
        _dualPaneState.update { it.copy(tabs = it.tabs + newTab, activeTabId = id) }
        loadFiles(path)
    }

    fun switchBrowserTab(tabId: String) {
        val tab = _dualPaneState.value.tabs.firstOrNull { it.id == tabId } ?: return
        _dualPaneState.update { it.copy(activeTabId = tabId) }
        _uiState.update { it.copy(pathStack = tab.pathStack, selectedCategory = FileCategory.ALL, searchQuery = "") }
        loadFiles(tab.path)
    }

    fun closeBrowserTab(tabId: String) {
        val cur = _dualPaneState.value
        if (cur.tabs.size <= 1) return
        val remaining = cur.tabs.filterNot { it.id == tabId }
        val nextActive = if (cur.activeTabId == tabId) remaining.first() else remaining.firstOrNull { it.id == cur.activeTabId } ?: remaining.first()
        _dualPaneState.update { it.copy(tabs = remaining, activeTabId = nextActive.id) }
        if (cur.activeTabId == tabId) {
            loadFiles(nextActive.path)
        }
    }

    fun loadSecondaryFiles(path: String) {
        viewModelScope.launch {
            _dualPaneState.update { it.copy(isSecondaryLoading = true, secondaryPath = path) }
            val files = if (path.startsWith("content://")) {
                volumeManager.listSafDirectory(path)
            } else {
                repository.getFilesForPath(path)
            }
            _dualPaneState.update { it.copy(secondaryFiles = files, isSecondaryLoading = false) }
        }
    }

    fun mountSafVolume(treeUri: Uri, label: String, type: String = "SD_CARD") {
        viewModelScope.launch {
            fileDao.upsertMountedVolume(MountedVolumeEntity(treeUri.toString(), label, type))
            showMessage("Mounted volume \"$label\"")
            loadFiles(treeUri.toString())
        }
    }

    fun unmountSafVolume(treeUri: String) {
        viewModelScope.launch {
            fileDao.deleteMountedVolume(treeUri)
            showMessage("Volume unmounted")
        }
    }

    fun openVolume(pathOrUri: String) {
        if (pathOrUri.startsWith("content://")) {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, currentPath = pathOrUri, pathStack = listOf(pathOrUri)) }
                val files = volumeManager.listSafDirectory(pathOrUri)
                _uiState.update { it.copy(files = files, isLoading = false) }
            }
        } else {
            _uiState.update { it.copy(pathStack = listOf(pathOrUri), selectedCategory = FileCategory.ALL, searchQuery = "") }
            loadFiles(pathOrUri)
        }
    }

    // ==================== MULTI-CLOUD, SYNC RULES & TRANSFER QUEUE ====================

    fun selectCloudProvider(provider: CloudProvider) {
        val url = secureTokenStore.getSecret("${provider.key}_url").orEmpty()
        val user = secureTokenStore.getSecret("${provider.key}_user").orEmpty()
        val token = secureTokenStore.getSecret("${provider.key}_token").orEmpty()
        _multiCloudState.update {
            MultiCloudUiState(
                activeProvider = provider,
                serverUrl = url,
                username = user,
                accessToken = token
            )
        }
        if (provider != CloudProvider.GOOGLE_DRIVE && (token.isNotBlank() || url.isNotBlank())) {
            refreshMultiCloud()
        }
    }

    fun saveMultiCloudCredentials(provider: CloudProvider, serverUrl: String, username: String, tokenOrPassword: String) {
        secureTokenStore.saveSecret("${provider.key}_url", serverUrl.trim())
        secureTokenStore.saveSecret("${provider.key}_user", username.trim())
        secureTokenStore.saveSecret("${provider.key}_token", tokenOrPassword.trim())
        _multiCloudState.update {
            it.copy(serverUrl = serverUrl.trim(), username = username.trim(), accessToken = tokenOrPassword.trim(), errorMessage = null)
        }
        refreshMultiCloud()
    }

    fun refreshMultiCloud(folderPath: String = _multiCloudState.value.currentFolder) {
        val st = _multiCloudState.value
        if (st.activeProvider == CloudProvider.GOOGLE_DRIVE) {
            syncDriveNow()
            return
        }
        viewModelScope.launch {
            _multiCloudState.update { it.copy(isBusy = true, errorMessage = null, currentFolder = folderPath) }
            val cfg = MultiCloudConfig(st.serverUrl, st.username, st.accessToken)
            multiCloudClients.listFiles(st.activeProvider, cfg, folderPath)
                .onSuccess { list -> _multiCloudState.update { it.copy(files = list, isBusy = false) } }
                .onFailure { err -> _multiCloudState.update { it.copy(isBusy = false, errorMessage = err.message) } }
        }
    }

    fun openMultiCloudItem(item: FileItem) {
        val st = _multiCloudState.value
        if (item.isDirectory) {
            val next = item.cloudId ?: item.name
            _multiCloudState.update { it.copy(folderStack = it.folderStack + next) }
            refreshMultiCloud(next)
            return
        }
        viewModelScope.launch {
            _multiCloudState.update { it.copy(isBusy = true, errorMessage = null) }
            val cfg = MultiCloudConfig(st.serverUrl, st.username, st.accessToken)
            multiCloudClients.downloadFile(st.activeProvider, cfg, item)
                .onSuccess { file ->
                    _multiCloudState.update { it.copy(isBusy = false) }
                    val local = FileItem(
                        id = file.absolutePath,
                        name = file.name,
                        path = file.absolutePath,
                        size = file.length(),
                        lastModified = file.lastModified(),
                        mimeType = repository.getMimeType(file),
                        isDirectory = false,
                        category = item.category
                    )
                    openFileInApp(local)
                }
                .onFailure { err -> _multiCloudState.update { it.copy(isBusy = false, errorMessage = err.message) } }
        }
    }

    fun uploadUriToMultiCloud(uri: Uri) {
        val st = _multiCloudState.value
        if (st.activeProvider == CloudProvider.GOOGLE_DRIVE) {
            uploadUriToDrive(uri)
            return
        }
        viewModelScope.launch {
            _multiCloudState.update { it.copy(isBusy = true, errorMessage = null) }
            val cfg = MultiCloudConfig(st.serverUrl, st.username, st.accessToken)
            multiCloudClients.uploadUri(st.activeProvider, cfg, uri, st.currentFolder)
                .onSuccess { msg ->
                    showMessage(msg)
                    refreshMultiCloud()
                }
                .onFailure { err -> _multiCloudState.update { it.copy(isBusy = false, errorMessage = err.message) } }
        }
    }

    fun pinDriveFileOffline(item: FileItem) {
        val token = driveAccessToken ?: run {
            showMessage("Connect Google Drive first.")
            return
        }
        viewModelScope.launch {
            transferQueueManager.downloadAndOptionallyPin(token, item, pinOffline = true)
                .onSuccess { showMessage("Pinned \"${item.name}\" for offline access") }
                .onFailure { showMessage("Pin failed: ${it.message}") }
        }
    }

    fun unpinDriveFile(entity: PinnedDriveFileEntity) {
        viewModelScope.launch {
            transferQueueManager.unpinDriveFile(entity)
            showMessage("Removed offline pin for \"${entity.name}\"")
        }
    }

    fun clearCompletedTransfers() {
        viewModelScope.launch { fileDao.clearCompletedTransfers() }
    }

    fun addSyncRule(rule: SyncRuleEntity) {
        viewModelScope.launch {
            fileDao.upsertSyncRule(rule)
            DriveSyncWorker.schedule(getApplication(), rule.wifiOnly, rule.chargingOnly)
            showMessage("Sync rule added for ${rule.driveFolderName}")
        }
    }

    fun deleteSyncRule(id: String) {
        viewModelScope.launch { fileDao.deleteSyncRule(id) }
    }

    // ==================== LAN / NETWORK SHARES ====================

    fun saveNetworkShare(share: NetworkShareEntity, password: String) {
        viewModelScope.launch {
            fileDao.upsertNetworkShare(share)
            if (password.isNotEmpty()) secureTokenStore.saveSecret("share_pw_${share.id}", password)
            showMessage("Saved ${share.protocol} share \"${share.alias}\"")
        }
    }

    fun deleteNetworkShare(share: NetworkShareEntity) {
        viewModelScope.launch {
            fileDao.deleteNetworkShare(share.id)
            secureTokenStore.saveSecret("share_pw_${share.id}", null)
            if (_networkState.value.activeShare?.id == share.id) {
                _networkState.value = NetworkBrowserState()
            }
        }
    }

    fun openNetworkShare(share: NetworkShareEntity, remotePath: String = share.basePath) {
        viewModelScope.launch {
            _networkState.update {
                it.copy(activeShare = share, currentPath = remotePath, isBusy = true, errorMessage = null)
            }
            val pw = secureTokenStore.getSecret("share_pw_${share.id}").orEmpty()
            networkClients.listDirectory(share, pw, remotePath)
                .onSuccess { list -> _networkState.update { it.copy(files = list, isBusy = false) } }
                .onFailure { err -> _networkState.update { it.copy(isBusy = false, errorMessage = err.message ?: "Connection failed") } }
        }
    }

    fun openNetworkItem(item: FileItem) {
        val share = _networkState.value.activeShare ?: return
        if (item.isDirectory) {
            val next = item.cloudId ?: item.name
            _networkState.update { it.copy(pathStack = it.pathStack + next) }
            openNetworkShare(share, next)
            return
        }
        viewModelScope.launch {
            _networkState.update { it.copy(isBusy = true, errorMessage = null) }
            val pw = secureTokenStore.getSecret("share_pw_${share.id}").orEmpty()
            networkClients.downloadFile(share, pw, item)
                .onSuccess { local ->
                    _networkState.update { it.copy(isBusy = false) }
                    openFileInApp(
                        FileItem(
                            id = local.absolutePath,
                            name = local.name,
                            path = local.absolutePath,
                            size = local.length(),
                            lastModified = local.lastModified(),
                            mimeType = repository.getMimeType(local),
                            isDirectory = false,
                            category = item.category
                        )
                    )
                }
                .onFailure { err -> _networkState.update { it.copy(isBusy = false, errorMessage = err.message) } }
        }
    }

    fun navigateNetworkBack(): Boolean {
        val st = _networkState.value
        val share = st.activeShare ?: return false
        if (st.pathStack.size > 1) {
            val stack = st.pathStack.dropLast(1)
            _networkState.update { it.copy(pathStack = stack) }
            openNetworkShare(share, stack.last())
            return true
        }
        _networkState.value = NetworkBrowserState()
        return true
    }

    // ==================== ENCRYPTED SAFE VAULT ====================

    fun moveFileToVault(item: FileItem) {
        val f = File(item.path)
        if (!f.exists() || f.isDirectory) {
            showMessage("Only local files can be moved to the Safe Vault.")
            return
        }
        viewModelScope.launch {
            vaultManager.lockFile(f, item.mimeType, deleteOriginal = true)
                .onSuccess {
                    repository.removeFilePathsFromDb(listOf(item.path))
                    loadFiles(_uiState.value.currentPath)
                    showMessage("Encrypted & locked \"${item.name}\" in Safe Vault")
                }
                .onFailure { showMessage("Vault error: ${it.message}") }
        }
    }

    fun importUriToVault(uri: Uri) {
        viewModelScope.launch {
            vaultManager.lockUri(uri)
                .onSuccess { showMessage("Encrypted \"${it.originalName}\" into Safe Vault") }
                .onFailure { showMessage("Import failed: ${it.message}") }
        }
    }

    fun openVaultItem(item: VaultItemEntity) {
        viewModelScope.launch {
            vaultManager.decryptToTempFile(item)
                .onSuccess { temp ->
                    openFileInApp(
                        FileItem(
                            id = temp.absolutePath,
                            name = item.originalName,
                            path = temp.absolutePath,
                            size = temp.length(),
                            lastModified = temp.lastModified(),
                            mimeType = item.mimeType,
                            isDirectory = false,
                            category = FileCategory.ALL
                        )
                    )
                }
                .onFailure { showMessage("Decrypt failed: ${it.message}") }
        }
    }

    fun restoreVaultItem(item: VaultItemEntity) {
        viewModelScope.launch {
            vaultManager.restoreItem(item, repository.receivedDir)
                .onSuccess { restored ->
                    repository.upsertLocalFileToDb(restored)
                    loadFiles(_uiState.value.currentPath)
                    showMessage("Restored \"${restored.name}\"")
                }
                .onFailure { showMessage("Restore failed: ${it.message}") }
        }
    }

    fun deleteVaultItem(item: VaultItemEntity) {
        viewModelScope.launch {
            vaultManager.deletePermanently(item)
            showMessage("Deleted \"${item.originalName}\" from Vault")
        }
    }

    // ==================== STORAGE CLEANER & RISK AUDIT ====================

    fun runCleanerAudit() {
        viewModelScope.launch {
            _cleanerState.update { it.copy(isScanning = true) }
            val buckets = cleanerEngine.runAudit()
            _cleanerState.update {
                CleanerUiState(isScanning = false, buckets = buckets, lastScanMs = System.currentTimeMillis())
            }
        }
    }

    fun cleanBucketItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val res = repository.deleteFiles(items)
            repository.removeFilePathsFromDb(items.map { it.path })
            showMessage("Cleaned ${res.deletedCount} item(s) to Trash Bin")
            loadFiles(_uiState.value.currentPath)
            runCleanerAudit()
        }
    }

    // ==================== APP LOCK & SETTINGS ====================

    fun hasAppPin(): Boolean = secureTokenStore.hasAppPin()
    fun setAppPin(pin: String) = secureTokenStore.setAppPin(pin)
    fun verifyAppPin(pin: String): Boolean = secureTokenStore.verifyAppPin(pin)

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAppLockEnabled(enabled) }
    }

    fun setAppLockTimeoutMs(timeoutMs: Long) {
        viewModelScope.launch { prefs.setAppLockTimeoutMs(timeoutMs) }
    }

    fun setIndexTextContentEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setIndexTextContentEnabled(enabled)
            if (enabled) syncIndexIfNeeded(forceFullScan = true)
        }
    }

    fun setBackgroundSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBackgroundSyncEnabled(enabled)
            StorageSyncWorker.schedule(getApplication(), enabled)
        }
    }
}
