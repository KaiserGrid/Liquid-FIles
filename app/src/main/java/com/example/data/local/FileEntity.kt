package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "starred_files")
data class StarredFileEntity(
    @PrimaryKey val path: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val isDirectory: Boolean,
    val isCloud: Boolean,
    val cloudId: String?
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val timestamp: Long
)

@Entity(tableName = "trash_files")
data class TrashFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val originalPath: String,
    val trashPath: String?,
    val size: Long,
    val lastModified: Long,
    val deletedAt: Long,
    val mimeType: String,
    val isDirectory: Boolean,
    val isCloud: Boolean,
    val cloudId: String?
)

@Entity(
    tableName = "indexed_files",
    indices = [
        Index(value = ["parentPath"]),
        Index(value = ["category"]),
        Index(value = ["name"]),
        Index(value = ["lastModified"]),
        Index(value = ["size"])
    ]
)
data class IndexedFileEntity(
    @PrimaryKey val path: String,
    val name: String,
    val parentPath: String,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val category: String,
    val isDirectory: Boolean,
    val contentUri: String? = null,
    val thumbnailUri: String? = null,
    val indexedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "") val contentSnippet: String = ""
)

@Fts4(contentEntity = IndexedFileEntity::class)
@Entity(tableName = "indexed_files_fts")
data class IndexedFileFtsEntity(
    val name: String,
    val path: String,
    val category: String,
    val contentSnippet: String
)

@Entity(tableName = "index_meta")
data class IndexMetaEntity(
    @PrimaryKey val id: Int = 1,
    val lastFullScanMs: Long = 0L,
    val lastMediaStoreDeltaSec: Long = 0L,
    val lastWatcherEventMs: Long = 0L,
    val totalIndexedFiles: Int = 0,
    val storageAccessMode: String = "NONE"
)

@Entity(tableName = "mounted_volumes")
data class MountedVolumeEntity(
    @PrimaryKey val treeUri: String,
    val label: String,
    val volumeType: String, // "SD_CARD", "USB_OTG", "CUSTOM_SAF"
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "network_shares")
data class NetworkShareEntity(
    @PrimaryKey val id: String,
    val alias: String,
    val protocol: String, // "SMB", "SFTP", "FTP", "FTPS", "WEBDAV"
    val host: String,
    val port: Int,
    val username: String,
    val basePath: String,
    val shareName: String = "",
    val useHttps: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_rules")
data class SyncRuleEntity(
    @PrimaryKey val id: String,
    val localFolderPath: String,
    val driveFolderId: String,
    val driveFolderName: String,
    val direction: String, // "TWO_WAY", "UPLOAD_ONLY", "DOWNLOAD_ONLY"
    val conflictPolicy: String, // "KEEP_NEWEST", "KEEP_BOTH", "PROMPT"
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val enabled: Boolean = true,
    val lastSyncMs: Long = 0L,
    val lastStatus: String = "Idle"
)

@Entity(tableName = "transfer_queue")
data class TransferQueueEntity(
    @PrimaryKey val id: String,
    val provider: String, // "GOOGLE_DRIVE", "ONEDRIVE", "DROPBOX", "WEBDAV", "NETWORK"
    val direction: String, // "UPLOAD", "DOWNLOAD"
    val fileName: String,
    val localPath: String,
    val remoteId: String,
    val mimeType: String,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val status: String, // "QUEUED", "RUNNING", "PAUSED", "COMPLETED", "FAILED", "CANCELLED"
    val errorMessage: String? = null,
    val pinOffline: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey val id: String,
    val originalName: String,
    val originalPath: String,
    val encryptedFilePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "pinned_drive_files")
data class PinnedDriveFileEntity(
    @PrimaryKey val remoteId: String,
    val name: String,
    val localCachePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val pinnedAt: Long = System.currentTimeMillis()
)
