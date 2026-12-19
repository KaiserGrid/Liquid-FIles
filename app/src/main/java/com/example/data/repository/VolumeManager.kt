package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.MountedVolumeEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val type: String, // "INTERNAL", "SD_CARD", "USB_OTG", "CUSTOM_SAF"
    val pathOrUri: String,
    val isSafTree: Boolean,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
}

class VolumeManager(private val context: Context) {

    fun listDetectedLocalVolumes(): List<StorageVolumeInfo> {
        val result = mutableListOf<StorageVolumeInfo>()
        val internal = Environment.getExternalStorageDirectory()
        val internalStats = readStats(internal)
        result.add(
            StorageVolumeInfo(
                id = "internal",
                label = "Internal Storage",
                type = "INTERNAL",
                pathOrUri = internal.absolutePath,
                isSafTree = false,
                totalBytes = internalStats.first,
                freeBytes = internalStats.second
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
                sm.storageVolumes.forEach { vol ->
                    if (!vol.isPrimary) {
                        val dir = vol.directory
                        val stats = if (dir != null && dir.exists()) readStats(dir) else 0L to 0L
                        val label = vol.getDescription(context)?.takeIf { it.isNotBlank() } ?: "External Volume"
                        val type = if (vol.isRemovable) "SD_CARD" else "USB_OTG"
                        result.add(
                            StorageVolumeInfo(
                                id = vol.uuid ?: label,
                                label = label,
                                type = type,
                                pathOrUri = dir?.absolutePath.orEmpty(),
                                isSafTree = dir == null || !dir.canRead(),
                                totalBytes = stats.first,
                                freeBytes = stats.second
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    fun toVolumeInfoList(mounted: List<MountedVolumeEntity>): List<StorageVolumeInfo> {
        val local = listDetectedLocalVolumes().toMutableList()
        mounted.forEach { entity ->
            val stats = readSafTreeStats(Uri.parse(entity.treeUri))
            local.add(
                StorageVolumeInfo(
                    id = entity.treeUri,
                    label = entity.label,
                    type = entity.volumeType,
                    pathOrUri = entity.treeUri,
                    isSafTree = true,
                    totalBytes = stats.first,
                    freeBytes = stats.second
                )
            )
        }
        return local
    }

    suspend fun listSafDirectory(treeUriStr: String): List<FileItem> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(treeUriStr)
        val root = DocumentFile.fromTreeUri(context, uri) ?: return@withContext emptyList()
        root.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            if (name.startsWith(".")) return@mapNotNull null
            val mime = doc.type ?: if (doc.isDirectory) "inode/directory" else "application/octet-stream"
            val docUri = doc.uri.toString()
            FileItem(
                id = docUri,
                name = name,
                path = docUri,
                size = if (doc.isDirectory) 0L else doc.length().coerceAtLeast(0L),
                lastModified = doc.lastModified(),
                mimeType = mime,
                isDirectory = doc.isDirectory,
                category = categoryFromMime(mime, name),
                thumbnailUri = if (!doc.isDirectory && mime.startsWith("image/")) docUri else null,
                contentUri = docUri
            )
        }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.getDefault()) }))
    }

    private fun readStats(dir: File): Pair<Long, Long> = runCatching {
        val stat = StatFs(dir.absolutePath)
        stat.totalBytes to stat.availableBytes
    }.getOrDefault(0L to 0L)

    private fun readSafTreeStats(uri: Uri): Pair<Long, Long> = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val stat = android.system.Os.fstatvfs(pfd.fileDescriptor)
                val total = stat.f_blocks * stat.f_frsize
                val free = stat.f_bavail * stat.f_frsize
                total to free
            } else 0L to 0L
        } ?: (0L to 0L)
    }.getOrDefault(0L to 0L)

    private fun categoryFromMime(mime: String, name: String): FileCategory {
        val m = mime.lowercase(Locale.US)
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            m.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif") -> FileCategory.IMAGES
            m.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "webm") -> FileCategory.VIDEOS
            m.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "m4a", "ogg") -> FileCategory.AUDIO
            m.contains("pdf") || m.startsWith("text/") -> FileCategory.DOCUMENTS
            ext == "apk" -> FileCategory.APPS
            ext in setOf("zip", "rar", "7z", "tar", "gz") -> FileCategory.ARCHIVES
            else -> FileCategory.ALL
        }
    }
}
