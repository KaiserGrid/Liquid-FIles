package com.example.data.duplicates

import android.content.Context
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class DuplicateMatchMode(val label: String) {
    SMART("Smart (Hash + Name)"),
    EXACT_HASH("Exact MD5 Hash"),
    NAME_ONLY("Matching Name")
}

data class DuplicateGroup(
    val id: String,
    val title: String,
    val matchReason: String,
    val isExactHash: Boolean,
    val items: List<FileItem>,
    val reclaimableBytes: Long
)

data class DuplicateScanResult(
    val scannedFilesCount: Int,
    val groups: List<DuplicateGroup>,
    val totalReclaimableBytes: Long,
    val totalDuplicateCopies: Int
)

object DuplicateFinder {

    suspend fun scanForDuplicates(
        context: Context,
        indexedFiles: List<FileItem>,
        mode: DuplicateMatchMode
    ): DuplicateScanResult = withContext(Dispatchers.IO) {
        val candidates = mutableMapOf<String, FileItem>()

        // 1. Add readable files from app-managed directories (archives, received, pdfs, docs)
        val appDirs = listOf("archives", "received", "pdfs", "docs")
            .map { File(context.filesDir, it) }
            .filter { it.exists() && it.isDirectory }

        appDirs.forEach { dir ->
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.canRead()) {
                    candidates[f.absolutePath] = FileItem(
                        id = f.absolutePath,
                        name = f.name,
                        path = f.absolutePath,
                        size = f.length(),
                        lastModified = f.lastModified(),
                        mimeType = guessMime(f),
                        isDirectory = false
                    )
                }
            }
        }

        // 2. Include visible/indexed files (excluding directories)
        indexedFiles.filterNot { it.isDirectory }.forEach { item ->
            candidates.putIfAbsent(item.path, item)
        }

        val allFiles = candidates.values.toList()
        val groups = mutableListOf<DuplicateGroup>()
        val alreadyGroupedIds = mutableSetOf<String>()

        // Pass A: Exact MD5 Hash (pre-grouped by exact size for speed!)
        if (mode == DuplicateMatchMode.EXACT_HASH || mode == DuplicateMatchMode.SMART) {
            val bySize = allFiles.groupBy { it.size }.filter { it.key > 0L && it.value.size >= 2 }
            bySize.values.forEach { sameSizeList ->
                val byHash = sameSizeList.groupBy { computeSignatureHash(it) }
                byHash.forEach { (hash, matched) ->
                    if (matched.size >= 2) {
                        val sorted = matched.sortedByDescending { it.lastModified }
                        val reclaimable = sorted.drop(1).sumOf { it.size }
                        groups.add(
                            DuplicateGroup(
                                id = "hash_$hash",
                                title = sorted.first().name,
                                matchReason = "Exact MD5 · ${hash.take(10)}…",
                                isExactHash = true,
                                items = sorted,
                                reclaimableBytes = reclaimable
                            )
                        )
                        sorted.forEach { alreadyGroupedIds.add(it.id) }
                    }
                }
            }
        }

        // Pass B: Normalized Filename matching
        if (mode == DuplicateMatchMode.NAME_ONLY || mode == DuplicateMatchMode.SMART) {
            val pool = if (mode == DuplicateMatchMode.SMART) {
                allFiles.filterNot { it.id in alreadyGroupedIds }
            } else {
                allFiles
            }

            val byNormalizedName = pool.groupBy { normalizeFileName(it.name) }
            byNormalizedName.forEach { (normName, matched) ->
                if (normName.isNotBlank() && matched.size >= 2) {
                    val sorted = matched.sortedByDescending { it.lastModified }
                    val reclaimable = sorted.drop(1).sumOf { it.size }
                    groups.add(
                        DuplicateGroup(
                            id = "name_$normName",
                            title = sorted.first().name,
                            matchReason = "Similar name match",
                            isExactHash = false,
                            items = sorted,
                            reclaimableBytes = reclaimable
                        )
                    )
                }
            }
        }

        val sortedGroups = groups.sortedByDescending { it.reclaimableBytes }
        DuplicateScanResult(
            scannedFilesCount = allFiles.size,
            groups = sortedGroups,
            totalReclaimableBytes = sortedGroups.sumOf { it.reclaimableBytes },
            totalDuplicateCopies = sortedGroups.sumOf { (it.items.size - 1).coerceAtLeast(0) }
        )
    }

    /**
     * Strips copy suffixes like " (1)", "_1", "_copy", "_restored_1234" so renamed duplicates match cleanly.
     */
    private fun normalizeFileName(name: String): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot).lowercase() else ""
        val cleaned = base
            .lowercase()
            .replace(Regex("(\\s*\\(\\d+\\)|_copy\\d*|_restored_\\d+|_\\d{1,2})$"), "")
            .trim()
        return "$cleaned$ext"
    }

    private fun computeSignatureHash(item: FileItem): String {
        val disk = if (!item.isCloud) File(item.path) else null
        if (disk != null && disk.exists() && disk.isFile && disk.canRead()) {
            return runCatching {
                val md = MessageDigest.getInstance("MD5")
                BufferedInputStream(FileInputStream(disk)).use { bis ->
                    val buf = ByteArray(16_384)
                    var read = bis.read(buf)
                    while (read != -1) {
                        md.update(buf, 0, read)
                        read = bis.read(buf)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }.getOrDefault("err_${item.id}")
        }
        // Fallback hash for cloud/sample items sharing identical name + size
        val md = MessageDigest.getInstance("MD5")
        val key = "${normalizeFileName(item.name)}|${item.size}"
        return md.digest(key.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun guessMime(file: File): String = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg", "png", "webp" -> "image/${file.extension.lowercase()}"
        "mp4", "mkv" -> "video/${file.extension.lowercase()}"
        "mp3", "wav" -> "audio/${file.extension.lowercase()}"
        "md", "markdown" -> "text/markdown"
        "txt", "kt", "json" -> "text/plain"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}
