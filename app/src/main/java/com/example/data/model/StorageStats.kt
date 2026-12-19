package com.example.data.model

enum class StorageBucket {
    VIDEOS, AUDIO, IMAGES, DOCUMENTS, APPS, ARCHIVES, OTHERS
}

data class StorageCategoryStat(
    val bucket: StorageBucket,
    val label: String,
    val bytes: Long,
    val fileCount: Int,
    val fraction: Float,
    val linkedCategory: FileCategory,
    val files: List<FileItem> = emptyList()
)

data class StorageBreakdown(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val indexedUserBytes: Long = 0L,
    val systemAndAppsBytes: Long = 0L,
    val categories: List<StorageCategoryStat> = emptyList(),
    val allIndexedFiles: List<FileItem> = emptyList(),
    val hasFullAccess: Boolean = false,
    val isEstimatedBreakdown: Boolean = false
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ZipResult(
    val archiveItem: FileItem,
    val compressedCount: Int
)

data class DeleteResult(
    val deletedIds: Set<String>,
    val deletedCount: Int,
    val freedBytes: Long
)
