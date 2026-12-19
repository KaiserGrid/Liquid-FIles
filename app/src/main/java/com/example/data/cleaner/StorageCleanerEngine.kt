package com.example.data.cleaner

import android.os.Environment
import com.example.data.local.FileDao
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class CleanerBucketType(val title: String, val subtitle: String, val riskLevel: String) {
    LARGE_FILES("Large Files (>100 MB)", "Biggest space consumers across storage", "INFO"),
    STALE_APKS("Stale APKs", "Downloaded installer packages older than 7 days", "HIGH"),
    OLD_DOWNLOADS("Old Downloads (>60d)", "Forgotten items in Downloads folder", "MEDIUM"),
    OLD_SCREENSHOTS("Old Screenshots (>90d)", "Screenshots saved over 3 months ago", "LOW"),
    WHATSAPP_TELEGRAM("Messaging Media", "WhatsApp & Telegram saved media/cache", "MEDIUM"),
    CACHE_TEMP("Cache & Temp Files", "Residual .tmp, .log, .bak, and cache folders", "MEDIUM"),
    DUPLICATE_BURSTS("Media Bursts", "Photos taken within 3 seconds of each other", "LOW"),
    EMPTY_FOLDERS("Empty Folders", "Zero-item directories cluttering storage", "LOW")
}

data class CleanerBucket(
    val type: CleanerBucketType,
    val items: List<FileItem>,
    val totalBytes: Long
)

/**
 * Real Storage Cleaner & Risk Audit engine powered by the local SQLite index
 * plus live filesystem empty-folder inspection.
 */
class StorageCleanerEngine(private val dao: FileDao) {

    suspend fun runAudit(): List<CleanerBucket> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val indexed = dao.getIndexedFilesOnce().filter { !it.isDirectory }
        val items = indexed.map { e ->
            FileItem(
                id = e.path,
                name = e.name,
                path = e.path,
                size = e.size,
                lastModified = e.lastModified,
                mimeType = e.mimeType,
                isDirectory = false,
                category = runCatching { FileCategory.valueOf(e.category) }.getOrDefault(FileCategory.ALL),
                thumbnailUri = e.thumbnailUri,
                contentUri = e.contentUri
            )
        }

        val largeFiles = items
            .filter { it.size >= 100L * 1024L * 1024L }
            .sortedByDescending { it.size }

        val staleApks = items
            .filter { it.name.endsWith(".apk", true) && (now - it.lastModified) >= 7 * dayMs }
            .sortedByDescending { it.size }

        val oldDownloads = items
            .filter {
                val p = it.path.lowercase(Locale.US)
                (p.contains("/download/") || p.contains("/downloads/")) &&
                    (now - it.lastModified) >= 60 * dayMs
            }
            .sortedByDescending { it.size }

        val oldScreenshots = items
            .filter {
                val p = it.path.lowercase(Locale.US)
                val n = it.name.lowercase(Locale.US)
                (p.contains("screenshot") || n.startsWith("screenshot")) &&
                    (now - it.lastModified) >= 90 * dayMs
            }
            .sortedByDescending { it.lastModified }

        val messagingMedia = items
            .filter {
                val p = it.path.lowercase(Locale.US)
                p.contains("/whatsapp/") || p.contains("/telegram/") || p.contains("com.whatsapp") || p.contains("org.telegram")
            }
            .sortedByDescending { it.size }

        val cacheTemp = items
            .filter {
                val p = it.path.lowercase(Locale.US)
                val n = it.name.lowercase(Locale.US)
                p.contains("/cache/") || p.contains("/.trash") ||
                    n.endsWith(".tmp") || n.endsWith(".log") || n.endsWith(".bak") || n.endsWith(".part")
            }
            .sortedByDescending { it.size }

        val burstPhotos = detectMediaBursts(items)
        val emptyDirs = findEmptyDirectories(Environment.getExternalStorageDirectory(), maxDepth = 4, limit = 150)

        listOf(
            CleanerBucket(CleanerBucketType.LARGE_FILES, largeFiles, largeFiles.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.STALE_APKS, staleApks, staleApks.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.WHATSAPP_TELEGRAM, messagingMedia, messagingMedia.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.OLD_DOWNLOADS, oldDownloads, oldDownloads.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.OLD_SCREENSHOTS, oldScreenshots, oldScreenshots.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.CACHE_TEMP, cacheTemp, cacheTemp.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.DUPLICATE_BURSTS, burstPhotos, burstPhotos.sumOf { it.size }),
            CleanerBucket(CleanerBucketType.EMPTY_FOLDERS, emptyDirs, 0L)
        )
    }

    private fun detectMediaBursts(items: List<FileItem>): List<FileItem> {
        val photos = items
            .filter { it.category == FileCategory.IMAGES && it.lastModified > 0L }
            .sortedBy { it.lastModified }
        val bursts = LinkedHashSet<FileItem>()
        for (i in 1 until photos.size) {
            val prev = photos[i - 1]
            val curr = photos[i]
            val diff = curr.lastModified - prev.lastModified
            if (diff in 1..3_000L) {
                bursts.add(prev)
                bursts.add(curr)
            }
        }
        return bursts.toList()
    }

    private fun findEmptyDirectories(root: File, maxDepth: Int, limit: Int): List<FileItem> {
        if (!root.exists() || !root.canRead()) return emptyList()
        val result = mutableListOf<FileItem>()
        val skipNames = setOf("Android", ".thumbnails", ".nomedia")
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || result.size >= limit) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            if (children.isEmpty() && dir.absolutePath != root.absolutePath) {
                result.add(
                    FileItem(
                        id = dir.absolutePath,
                        name = dir.name,
                        path = dir.absolutePath,
                        size = 0L,
                        lastModified = dir.lastModified(),
                        mimeType = "inode/directory",
                        isDirectory = true,
                        category = FileCategory.ALL
                    )
                )
                return
            }
            children.forEach { child ->
                if (child.isDirectory && !child.name.startsWith('.') && child.name !in skipNames) {
                    walk(child, depth + 1)
                }
            }
        }
        walk(root, 0)
        return result
    }
}
