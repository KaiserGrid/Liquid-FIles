package com.example.ui.viewmodel

import android.os.Environment
import com.example.data.cleaner.CleanerBucket
import com.example.data.cloud.CloudProvider
import com.example.data.local.NetworkShareEntity
import com.example.data.model.FileItem
import com.example.data.repository.FileClipboard
import com.example.data.repository.StorageVolumeInfo

data class BrowserTab(
    val id: String,
    val label: String,
    val path: String,
    val pathStack: List<String> = listOf(path)
)

data class UndoEvent(
    val message: String,
    val actionLabel: String = "Undo",
    val onUndo: suspend () -> Unit
)

data class MultiCloudUiState(
    val activeProvider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    val serverUrl: String = "",
    val username: String = "",
    val accessToken: String = "",
    val currentFolder: String = "",
    val folderStack: List<String> = listOf(""),
    val files: List<FileItem> = emptyList(),
    val isBusy: Boolean = false,
    val errorMessage: String? = null
)

data class NetworkBrowserState(
    val activeShare: NetworkShareEntity? = null,
    val currentPath: String = "",
    val pathStack: List<String> = listOf(""),
    val files: List<FileItem> = emptyList(),
    val isBusy: Boolean = false,
    val errorMessage: String? = null
)

data class CleanerUiState(
    val isScanning: Boolean = false,
    val buckets: List<CleanerBucket> = emptyList(),
    val lastScanMs: Long = 0L
)

data class DualPaneState(
    val tabs: List<BrowserTab> = listOf(
        BrowserTab(
            id = "tab_1",
            label = "Internal",
            path = Environment.getExternalStorageDirectory().absolutePath
        )
    ),
    val activeTabId: String = "tab_1",
    val secondaryPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val secondaryFiles: List<FileItem> = emptyList(),
    val isSecondaryLoading: Boolean = false,
    val clipboard: FileClipboard? = null,
    val mountedVolumes: List<StorageVolumeInfo> = emptyList()
)
