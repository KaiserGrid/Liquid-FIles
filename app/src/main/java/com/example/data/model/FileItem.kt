package com.example.data.model

enum class FileCategory {
    ALL, IMAGES, VIDEOS, AUDIO, DOCUMENTS, APPS, ARCHIVES, CLOUD
}

enum class SortBy {
    NAME, DATE, SIZE, TYPE
}

data class FileItem(
    val id: String,
    val name: String,
    val path: String,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val isDirectory: Boolean,
    val isCloud: Boolean = false,
    val cloudId: String? = null,
    val isStarred: Boolean = false,
    val category: FileCategory = FileCategory.ALL,
    val thumbnailUri: String? = null,
    val contentUri: String? = null
)
