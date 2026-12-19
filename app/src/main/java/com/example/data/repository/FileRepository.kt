package com.example.data.repository

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.local.FileDao
import com.example.data.local.IndexMetaEntity
import com.example.data.local.IndexedFileEntity
import com.example.data.local.StarredFileEntity
import com.example.data.local.TrashFileEntity
import com.example.data.model.DeleteResult
import com.example.data.model.ExifEntry
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.FileProperties
import com.example.data.model.StorageBreakdown
import com.example.data.model.StorageBucket
import com.example.data.model.StorageCategoryStat
import com.example.data.model.TrashItem
import com.example.data.model.ZipResult
import com.example.data.permissions.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileRepository(private val context: Context, private val fileDao: FileDao) {

    val trashFiles: Flow<List<TrashItem>> = fileDao.getTrashFiles().map { list ->
        list.map { entity ->
            TrashItem(
                id = entity.id,
                name = entity.name,
                originalPath = entity.originalPath,
                trashPath = entity.trashPath,
                size = entity.size,
                lastModified = entity.lastModified,
                deletedAt = entity.deletedAt,
                mimeType = entity.mimeType,
                isDirectory = entity.isDirectory,
                isCloud = entity.isCloud,
                cloudId = entity.cloudId,
                category = getCategoryFromMime(entity.mimeType, entity.name)
            )
        }
    }

    val trashDir: File
        get() = File(context.filesDir, "trash").apply { mkdirs() }

    val receivedDir: File
        get() = File(context.filesDir, "received").apply { mkdirs() }

    val driveSyncDir: File
        get() = File(context.filesDir, "drive_sync").apply { mkdirs() }

    val starredFiles: Flow<List<FileItem>> = fileDao.getStarredFiles().map { list ->
        list.map { entity ->
            FileItem(
                id = entity.path,
                name = entity.name,
                path = entity.path,
                size = entity.size,
                lastModified = entity.lastModified,
                mimeType = entity.mimeType,
                isDirectory = entity.isDirectory,
                isCloud = entity.isCloud,
                cloudId = entity.cloudId,
                isStarred = true,
                category = getCategoryFromMime(entity.mimeType, entity.name),
                thumbnailUri = if (!entity.isDirectory && entity.mimeType.startsWith("image/")) entity.path else null
            )
        }
    }

    val indexMeta: Flow<IndexMetaEntity?> = fileDao.observeIndexMeta()

    val indexedFilesFlow: Flow<List<FileItem>> = combine(
        fileDao.observeIndexedFiles(),
        fileDao.getStarredFiles()
    ) { indexed, starred ->
        val starredPaths = starred.mapTo(HashSet(starred.size)) { it.path }
        indexed.map { entity -> entity.toFileItem(entity.path in starredPaths) }
    }

    private fun IndexedFileEntity.toFileItem(isStarred: Boolean): FileItem {
        val cat = runCatching { FileCategory.valueOf(category) }.getOrDefault(FileCategory.ALL)
        return FileItem(
            id = path,
            name = name,
            path = path,
            size = size,
            lastModified = lastModified,
            mimeType = mimeType,
            isDirectory = isDirectory,
            isStarred = isStarred,
            category = cat,
            thumbnailUri = thumbnailUri,
            contentUri = contentUri
        )
    }

    private fun extractContentSnippet(file: File, enabled: Boolean): String {
        if (!enabled || !file.isFile || !file.canRead()) return ""
        val ext = file.extension.lowercase(Locale.US)
        if (ext !in TEXT_INDEX_EXTENSIONS || file.length() > 512 * 1024L) return ""
        return runCatching {
            file.inputStream().bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(1200)
                val read = reader.read(buf)
                if (read > 0) String(buf, 0, read).replace(Regex("\\s+"), " ").trim() else ""
            }
        }.getOrDefault("")
    }

    private fun FileItem.toIndexedEntity(
        now: Long = System.currentTimeMillis(),
        indexTextContent: Boolean = false
    ): IndexedFileEntity {
        val parent = if (path.startsWith("/")) File(path).parent.orEmpty() else ""
        val snippet = if (indexTextContent && path.startsWith("/")) {
            extractContentSnippet(File(path), true)
        } else ""
        return IndexedFileEntity(
            path = path,
            name = name,
            parentPath = parent,
            size = size,
            lastModified = lastModified,
            mimeType = mimeType,
            category = category.name,
            isDirectory = isDirectory,
            contentUri = contentUri,
            thumbnailUri = thumbnailUri,
            indexedAt = now,
            contentSnippet = snippet
        )
    }

    suspend fun getCachedIndexedCount(): Int = withContext(Dispatchers.IO) {
        fileDao.getIndexedCount()
    }

    suspend fun getIndexMetaOnce(): IndexMetaEntity? = withContext(Dispatchers.IO) {
        fileDao.getIndexMeta()
    }

    suspend fun shouldRunFullIndex(currentStatus: com.example.data.permissions.StorageAccessStatus): Boolean =
        withContext(Dispatchers.IO) {
            val count = fileDao.getIndexedCount()
            if (count == 0) return@withContext true
            val meta = fileDao.getIndexMeta() ?: return@withContext true
            val prevStatus = runCatching {
                com.example.data.permissions.StorageAccessStatus.valueOf(meta.storageAccessMode)
            }.getOrDefault(com.example.data.permissions.StorageAccessStatus.NONE)
            if (currentStatus.ordinal > prevStatus.ordinal) return@withContext true
            val staleMs = 6L * 60L * 60L * 1000L // 6 hours
            (System.currentTimeMillis() - meta.lastFullScanMs) > staleMs
        }

    suspend fun performFullIndexToDb(indexTextContent: Boolean = false): List<FileItem> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val status = StoragePermissionHelper.getStatus(context)
        val items = indexAllDeviceFiles()
        val entities = items.map { it.toIndexedEntity(nowMs, indexTextContent) }
        val meta = IndexMetaEntity(
            id = 1,
            lastFullScanMs = nowMs,
            lastMediaStoreDeltaSec = nowSec,
            lastWatcherEventMs = nowMs,
            totalIndexedFiles = entities.size,
            storageAccessMode = status.name
        )
        fileDao.replaceAllIndexedFiles(entities, meta)
        items
    }

    /**
     * Fast incremental sync: queries only MediaStore rows modified since lastMediaStoreDeltaSec
     * and prunes missing local paths without walking the entire filesystem.
     */
    suspend fun syncMediaStoreDeltaToDb(): Int = withContext(Dispatchers.IO) {
        val hasFullAccess = StoragePermissionHelper.hasFullStorageAccess(context)
        val hasMedia = StoragePermissionHelper.hasMediaAccess(context)
        if (!hasFullAccess && !hasMedia) return@withContext 0

        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val prevMeta = fileDao.getIndexMeta()
        val sinceSec = ((prevMeta?.lastMediaStoreDeltaSec ?: 0L) - 5L).coerceAtLeast(0L)
        if (sinceSec <= 0L) {
            // No baseline yet — let full index build it cleanly
            performFullIndexToDb()
            return@withContext fileDao.getIndexedCount()
        }

        val upserts = mutableListOf<IndexedFileEntity>()
        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns._ID
            )
            val selection = "${MediaStore.Files.FileColumns.DATE_MODIFIED} >= ?"
            val selectionArgs = arrayOf(sinceSec.toString())
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)

                while (cursor.moveToNext()) {
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    if (size <= 0L) continue
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val rowId = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val contentUri = if (rowId >= 0L) Uri.withAppendedPath(uri, rowId.toString()).toString() else null

                    if (!dataPath.isNullOrBlank()) {
                        val file = File(dataPath)
                        if (file.exists() && file.isFile && !file.name.startsWith(".")) {
                            val mime = rawMime?.takeIf { it.isNotBlank() } ?: getMimeType(file)
                            upserts.add(
                                IndexedFileEntity(
                                    path = file.absolutePath,
                                    name = file.name,
                                    parentPath = file.parent.orEmpty(),
                                    size = file.length(),
                                    lastModified = file.lastModified(),
                                    mimeType = mime,
                                    category = getCategoryFromMime(mime, file.name).name,
                                    isDirectory = false,
                                    contentUri = contentUri,
                                    thumbnailUri = if (mime.startsWith("image/")) file.absolutePath else null,
                                    indexedAt = nowMs
                                )
                            )
                            continue
                        }
                    }

                    if (!rawName.isNullOrBlank() && contentUri != null) {
                        val mime = rawMime?.takeIf { it.isNotBlank() } ?: guessMimeFromName(rawName)
                        val path = dataPath ?: contentUri
                        upserts.add(
                            IndexedFileEntity(
                                path = path,
                                name = rawName,
                                parentPath = dataPath?.let { File(it).parent }.orEmpty(),
                                size = size,
                                lastModified = modSec * 1000L,
                                mimeType = mime,
                                category = getCategoryFromMime(mime, rawName).name,
                                isDirectory = false,
                                contentUri = contentUri,
                                thumbnailUri = if (mime.startsWith("image/")) contentUri else null,
                                indexedAt = nowMs
                            )
                        )
                    }
                }
            }
        }

        if (upserts.isNotEmpty()) {
            upserts.chunked(500).forEach { fileDao.upsertIndexedFiles(it) }
        }

        // Light prune of deleted local files when full access allows checking File.exists()
        if (hasFullAccess) {
            val missing = fileDao.getIndexedLocalPaths().filter { p -> !File(p).exists() }
            if (missing.isNotEmpty()) {
                missing.chunked(400).forEach { fileDao.deleteIndexedByPaths(it) }
            }
        }

        val total = fileDao.getIndexedCount()
        fileDao.upsertIndexMeta(
            (prevMeta ?: IndexMetaEntity()).copy(
                lastMediaStoreDeltaSec = nowSec,
                lastWatcherEventMs = nowMs,
                totalIndexedFiles = total,
                storageAccessMode = StoragePermissionHelper.getStatus(context).name
            )
        )
        upserts.size
    }

    /**
     * Incrementally updates or removes changed paths reported by FileObserver or in-app mutations.
     */
    suspend fun syncPathsBatchToDb(paths: List<String>) = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext
        val nowMs = System.currentTimeMillis()
        val toUpsert = mutableListOf<IndexedFileEntity>()
        val toDelete = mutableListOf<String>()

        paths.distinct().forEach { path ->
            val file = File(path)
            when {
                !file.exists() -> {
                    toDelete.add(path)
                    fileDao.deleteIndexedByPrefix(path, "$path${File.separator}%")
                }
                file.isFile && !file.name.startsWith(".") && file.length() > 0L -> {
                    val mime = getMimeType(file)
                    toUpsert.add(
                        IndexedFileEntity(
                            path = file.absolutePath,
                            name = file.name,
                            parentPath = file.parent.orEmpty(),
                            size = file.length(),
                            lastModified = file.lastModified(),
                            mimeType = mime,
                            category = getCategoryFromMime(mime, file.name).name,
                            isDirectory = false,
                            contentUri = null,
                            thumbnailUri = if (mime.startsWith("image/")) file.absolutePath else null,
                            indexedAt = nowMs
                        )
                    )
                }
                file.isFile && file.length() <= 0L -> {
                    toDelete.add(path)
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            toUpsert.chunked(500).forEach { fileDao.upsertIndexedFiles(it) }
        }
        if (toDelete.isNotEmpty()) {
            toDelete.chunked(400).forEach { fileDao.deleteIndexedByPaths(it) }
        }
        val prev = fileDao.getIndexMeta()
        val count = fileDao.getIndexedCount()
        fileDao.upsertIndexMeta(
            (prev ?: IndexMetaEntity()).copy(
                lastWatcherEventMs = nowMs,
                totalIndexedFiles = count
            )
        )
    }

    suspend fun removeFilePathsFromDb(paths: List<String>) = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext
        paths.forEach { p ->
            fileDao.deleteIndexedByPrefix(p, "$p${File.separator}%")
        }
        val prev = fileDao.getIndexMeta()
        fileDao.upsertIndexMeta(
            (prev ?: IndexMetaEntity()).copy(
                lastWatcherEventMs = System.currentTimeMillis(),
                totalIndexedFiles = fileDao.getIndexedCount()
            )
        )
    }

    suspend fun upsertLocalFileToDb(file: File) = withContext(Dispatchers.IO) {
        syncPathsBatchToDb(listOf(file.absolutePath))
    }

    suspend fun getFilesForPath(pathStr: String): List<FileItem> = withContext(Dispatchers.IO) {
        val dir = File(pathStr)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
            return@withContext emptyList()
        }
        val starredSet = fileDao.getStarredPathsSet()
        val list = mutableListOf<FileItem>()
        dir.listFiles()?.forEach { file ->
            if (file.name.startsWith(".")) return@forEach
            val mime = getMimeType(file)
            val category = getCategoryFromMime(mime, file.name)
            val path = file.absolutePath
            list.add(
                FileItem(
                    id = path,
                    name = file.name,
                    path = path,
                    size = if (file.isDirectory) 0L else file.length(),
                    lastModified = file.lastModified(),
                    mimeType = mime,
                    isDirectory = file.isDirectory,
                    category = category,
                    isStarred = path in starredSet,
                    thumbnailUri = if (!file.isDirectory && mime.startsWith("image/")) path else null
                )
            )
        }
        list.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.getDefault()) }))
    }

    suspend fun indexAllDeviceFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val starredSet = fileDao.getStarredPathsSet()
        val seenPaths = HashSet<String>(1024)
        val result = ArrayList<FileItem>(512)

        fun addFile(file: File, knownMime: String? = null) {
            if (!file.exists() || !file.isFile) return
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (!seenPaths.add(canonical)) return
            val size = file.length()
            if (size <= 0L) return
            val mime = knownMime?.takeIf { it.isNotBlank() } ?: getMimeType(file)
            val category = getCategoryFromMime(mime, file.name)
            result.add(
                FileItem(
                    id = file.absolutePath,
                    name = file.name,
                    path = file.absolutePath,
                    size = size,
                    lastModified = file.lastModified(),
                    mimeType = mime,
                    isDirectory = false,
                    category = category,
                    isStarred = file.absolutePath in starredSet,
                    thumbnailUri = if (mime.startsWith("image/")) file.absolutePath else null
                )
            )
        }

        // 1. Recursive scan when All Files Access or legacy storage access is granted
        val hasFullAccess = StoragePermissionHelper.hasFullStorageAccess(context)
        if (hasFullAccess) {
            val root = Environment.getExternalStorageDirectory()
            walkStorageDirectory(root, depth = 0, maxDepth = 10, maxFiles = 20_000) { file ->
                addFile(file)
            }
        }

        // 2. Supplement via MediaStore (also works when only media permissions are granted)
        if (StoragePermissionHelper.hasMediaAccess(context) || hasFullAccess) {
            runCatching {
                val uri = MediaStore.Files.getContentUri("external")
                val projection = arrayOf(
                    MediaStore.Files.FileColumns.DATA,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns._ID
                )
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                    val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                    val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                    val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)

                    while (cursor.moveToNext()) {
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        if (size <= 0L) continue
                        val dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                        val rowId = if (idCol >= 0) cursor.getLong(idCol) else -1L

                        if (!dataPath.isNullOrBlank()) {
                            val file = File(dataPath)
                            if (file.exists() && file.isFile) {
                                addFile(file, rawMime)
                                continue
                            }
                            if (!seenPaths.add(dataPath)) continue
                        }

                        if (!rawName.isNullOrBlank() && rowId >= 0L) {
                            val contentUri = Uri.withAppendedPath(uri, rowId.toString()).toString()
                            val mime = rawMime?.takeIf { it.isNotBlank() } ?: guessMimeFromName(rawName)
                            val cat = getCategoryFromMime(mime, rawName)
                            val path = dataPath ?: contentUri
                            if (dataPath == null && !seenPaths.add(contentUri)) continue
                            result.add(
                                FileItem(
                                    id = path,
                                    name = rawName,
                                    path = path,
                                    size = size,
                                    lastModified = modSec * 1000L,
                                    mimeType = mime,
                                    isDirectory = false,
                                    category = cat,
                                    isStarred = path in starredSet,
                                    thumbnailUri = if (mime.startsWith("image/")) contentUri else null,
                                    contentUri = contentUri
                                )
                            )
                        }
                    }
                }
            }
        }

        // 3. Always include app's own real managed directories (received transfers, PDFs, docs, archives, synced Drive files)
        listOf(
            receivedDir,
            File(context.filesDir, "pdfs"),
            File(context.filesDir, "docs"),
            File(context.filesDir, "archives"),
            driveSyncDir
        ).filter { it.exists() && it.isDirectory }.forEach { dir ->
            walkStorageDirectory(dir, depth = 0, maxDepth = 4, maxFiles = 2000) { file ->
                addFile(file)
            }
        }

        result
    }

    private fun walkStorageDirectory(
        dir: File,
        depth: Int,
        maxDepth: Int,
        maxFiles: Int,
        counter: IntArray = intArrayOf(0),
        onFile: (File) -> Unit
    ) {
        if (depth > maxDepth || counter[0] >= maxFiles) return
        val name = dir.name
        if (depth > 0 && (name.startsWith(".") || name == "cache")) return
        val pathLower = dir.absolutePath.lowercase(Locale.US)
        if (pathLower.endsWith("/android/data") || pathLower.endsWith("/android/obb")) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (counter[0] >= maxFiles) return
            if (child.isDirectory) {
                walkStorageDirectory(child, depth + 1, maxDepth, maxFiles, counter, onFile)
            } else if (child.isFile && !child.name.startsWith(".")) {
                counter[0]++
                onFile(child)
            }
        }
    }

    suspend fun getFilesByCategory(
        category: FileCategory,
        preIndexed: List<FileItem>? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (preIndexed != null) {
            return@withContext if (category == FileCategory.ALL) preIndexed else preIndexed.filter { it.category == category }
        }
        val starredSet = fileDao.getStarredPathsSet()
        val entities = if (category == FileCategory.ALL) {
            fileDao.getIndexedFilesOnce()
        } else {
            fileDao.getIndexedByCategory(category.name)
        }
        if (entities.isEmpty() && fileDao.getIndexedCount() == 0) {
            val all = performFullIndexToDb()
            return@withContext if (category == FileCategory.ALL) all else all.filter { it.category == category }
        }
        entities.map { it.toFileItem(it.path in starredSet) }
    }

    suspend fun searchAcrossDevice(
        query: String,
        category: FileCategory,
        preIndexed: List<FileItem>? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        val qLower = q.lowercase(Locale.getDefault())
        val starredSet = fileDao.getStarredPathsSet()

        if (q.isNotEmpty()) {
            // 1. Sub-10ms SQLite FTS4 full-text search across names, paths, and indexed content snippets
            val ftsQuery = buildFtsQuery(q)
            if (ftsQuery.isNotEmpty()) {
                val ftsHits = runCatching {
                    if (category == FileCategory.ALL) {
                        fileDao.searchIndexedFts(ftsQuery)
                    } else {
                        fileDao.searchIndexedFtsByCategory(ftsQuery, category.name)
                    }
                }.getOrDefault(emptyList())
                if (ftsHits.isNotEmpty()) {
                    return@withContext ftsHits.map { it.toFileItem(it.path in starredSet) }
                }
            }
            // 2. Fallback to indexed SQL LIKE (catches substrings inside filenames & content snippets)
            val likeHits = runCatching {
                if (category == FileCategory.ALL) {
                    fileDao.searchIndexedByName(q)
                } else {
                    fileDao.searchIndexedByNameAndCategory(q, category.name)
                }
            }.getOrDefault(emptyList())
            if (likeHits.isNotEmpty()) {
                return@withContext likeHits.map { it.toFileItem(it.path in starredSet) }
            }
        }

        // 3. Final fallback for fuzzy subsequence matching
        if (preIndexed != null) {
            return@withContext preIndexed.filter { item ->
                val catOk = category == FileCategory.ALL || item.category == category
                val matchOk = qLower.isEmpty() ||
                    item.name.lowercase(Locale.getDefault()).contains(qLower) ||
                    fuzzySubseq(item.name.lowercase(Locale.getDefault()), qLower)
                catOk && matchOk
            }
        }
        val candidates = if (category == FileCategory.ALL) {
            fileDao.getIndexedFilesOnce()
        } else {
            fileDao.getIndexedByCategory(category.name)
        }.map { it.toFileItem(it.path in starredSet) }

        if (qLower.isEmpty()) return@withContext candidates
        candidates.filter { item ->
            val lower = item.name.lowercase(Locale.getDefault())
            lower.contains(qLower) || fuzzySubseq(lower, qLower)
        }
    }

    private fun buildFtsQuery(raw: String): String {
        val tokens = raw
            .split(Regex("[^A-Za-z0-9_]+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
        return tokens.joinToString(" ") { "$it*" }
    }

    private fun fuzzySubseq(text: String, query: String): Boolean {
        var t = 0
        var q = 0
        while (t < text.length && q < query.length) {
            if (text[t] == query[q]) q++
            t++
        }
        return q == query.length
    }

    fun createFileItemFromUri(uri: Uri): FileItem? {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "picked_file"
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) displayName = c.getString(nIdx)
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx).coerceAtLeast(0L)
                }
            }
            val mime = resolver.getType(uri) ?: guessMimeFromName(displayName)
            FileItem(
                id = uri.toString(),
                name = displayName,
                path = uri.toString(),
                size = size,
                lastModified = System.currentTimeMillis(),
                mimeType = mime,
                isDirectory = false,
                isCloud = false,
                category = getCategoryFromMime(mime, displayName),
                thumbnailUri = if (mime.startsWith("image/")) uri.toString() else null,
                contentUri = uri.toString()
            )
        }.getOrNull()
    }

    suspend fun toggleStar(item: FileItem) = withContext(Dispatchers.IO) {
        if (item.isStarred) {
            fileDao.unstarFile(item.path)
        } else {
            fileDao.starFile(
                StarredFileEntity(
                    path = item.path,
                    name = item.name,
                    size = item.size,
                    lastModified = item.lastModified,
                    mimeType = item.mimeType,
                    isDirectory = item.isDirectory,
                    isCloud = item.isCloud,
                    cloudId = item.cloudId
                )
            )
        }
    }

    suspend fun compressFilesToZip(
        items: List<FileItem>,
        rawArchiveName: String,
        targetDirectoryPath: String
    ): ZipResult = withContext(Dispatchers.IO) {
        val sanitizedBase = rawArchiveName
            .trim()
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .removePrefix(".")
            .removeSuffix(".zip")
            .ifBlank { "LiquidArchive_${System.currentTimeMillis()}" }
        val fileName = "$sanitizedBase.zip"

        val preferredDir = File(targetDirectoryPath)
        val outputDir = if (preferredDir.exists() && preferredDir.isDirectory && preferredDir.canWrite()) {
            preferredDir
        } else {
            File(context.filesDir, "archives").apply { mkdirs() }
        }

        var zipFile = File(outputDir, fileName)
        var counter = 1
        while (zipFile.exists()) {
            zipFile = File(outputDir, "${sanitizedBase}_$counter.zip")
            counter++
        }

        val addedEntryNames = mutableSetOf<String>()
        var compressedCount = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            val buffer = ByteArray(8192)
            items.forEach { item ->
                val diskFile = if (!item.isCloud && item.contentUri == null) File(item.path) else null
                if (diskFile != null && diskFile.exists() && diskFile.canRead()) {
                    if (diskFile.isDirectory) {
                        addDirectoryToZip(diskFile, diskFile.name, zos, buffer, addedEntryNames)
                    } else {
                        val entryName = uniqueEntryName(diskFile.name, addedEntryNames)
                        zos.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(diskFile)).use { bis ->
                            var read = bis.read(buffer)
                            while (read != -1) {
                                zos.write(buffer, 0, read)
                                read = bis.read(buffer)
                            }
                        }
                        zos.closeEntry()
                    }
                    compressedCount++
                } else if (item.contentUri != null) {
                    val uri = Uri.parse(item.contentUri)
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { ins ->
                            val entryName = uniqueEntryName(item.name, addedEntryNames)
                            zos.putNextEntry(ZipEntry(entryName))
                            var read = ins.read(buffer)
                            while (read != -1) {
                                zos.write(buffer, 0, read)
                                read = ins.read(buffer)
                            }
                            zos.closeEntry()
                            compressedCount++
                        }
                    }
                }
            }
        }

        val archiveItem = FileItem(
            id = zipFile.absolutePath,
            name = zipFile.name,
            path = zipFile.absolutePath,
            size = zipFile.length(),
            lastModified = zipFile.lastModified(),
            mimeType = "application/zip",
            isDirectory = false,
            isCloud = false,
            isStarred = false,
            category = FileCategory.ARCHIVES
        )

        ZipResult(archiveItem = archiveItem, compressedCount = compressedCount)
    }

    private fun addDirectoryToZip(
        dir: File,
        prefix: String,
        zos: ZipOutputStream,
        buffer: ByteArray,
        addedNames: MutableSet<String>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val childName = "$prefix/${child.name}"
            if (child.isDirectory) {
                addDirectoryToZip(child, childName, zos, buffer, addedNames)
            } else if (child.canRead()) {
                val entryName = uniqueEntryName(childName, addedNames)
                zos.putNextEntry(ZipEntry(entryName))
                BufferedInputStream(FileInputStream(child)).use { bis ->
                    var read = bis.read(buffer)
                    while (read != -1) {
                        zos.write(buffer, 0, read)
                        read = bis.read(buffer)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    private fun uniqueEntryName(name: String, used: MutableSet<String>): String {
        val safeName = name.replace("\\", "/").trimStart('/')
        if (used.add(safeName)) return safeName
        val dot = safeName.lastIndexOf('.')
        val base = if (dot > 0) safeName.substring(0, dot) else safeName
        val ext = if (dot > 0) safeName.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "${base}_$i$ext"
            if (used.add(candidate)) return candidate
            i++
        }
    }

    suspend fun deleteFiles(items: List<FileItem>): DeleteResult = withContext(Dispatchers.IO) {
        val deletedIds = mutableSetOf<String>()
        var freedBytes = 0L
        val now = System.currentTimeMillis()

        items.forEach { item ->
            val diskFile = if (!item.isCloud && !item.path.startsWith("content://")) File(item.path) else null
            var movedTrashPath: String? = null
            var itemSize = item.size

            if (diskFile != null && diskFile.exists()) {
                itemSize = computeSizeRecursively(diskFile)
                val targetTrash = File(trashDir, "${UUID.randomUUID()}_${diskFile.name}")
                val moved = diskFile.renameTo(targetTrash) || runCatching {
                    diskFile.copyRecursively(targetTrash, overwrite = true) && diskFile.deleteRecursively()
                }.getOrDefault(false)
                if (moved) {
                    movedTrashPath = targetTrash.absolutePath
                } else {
                    return@forEach
                }
            } else if (item.contentUri != null) {
                val deleted = runCatching {
                    context.contentResolver.delete(Uri.parse(item.contentUri), null, null) > 0
                }.getOrDefault(false)
                if (!deleted) return@forEach
            } else {
                return@forEach
            }

            fileDao.insertTrashFile(
                TrashFileEntity(
                    id = item.id,
                    name = item.name,
                    originalPath = item.path,
                    trashPath = movedTrashPath,
                    size = itemSize,
                    lastModified = item.lastModified,
                    deletedAt = now,
                    mimeType = item.mimeType,
                    isDirectory = item.isDirectory,
                    isCloud = item.isCloud,
                    cloudId = item.cloudId
                )
            )
            freedBytes += itemSize
            deletedIds.add(item.id)
            fileDao.unstarFile(item.path)
        }

        DeleteResult(
            deletedIds = deletedIds,
            deletedCount = deletedIds.size,
            freedBytes = freedBytes
        )
    }

    suspend fun restoreTrashItem(item: TrashItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val trashedFile = item.trashPath?.let { File(it) }
            if (trashedFile != null && trashedFile.exists()) {
                var target = File(item.originalPath)
                val parent = target.parentFile
                if (parent == null || (!parent.exists() && !parent.mkdirs()) || !parent.canWrite()) {
                    target = File(receivedDir, item.name)
                }
                if (target.exists()) {
                    val dot = item.name.lastIndexOf('.')
                    val base = if (dot > 0) item.name.substring(0, dot) else item.name
                    val ext = if (dot > 0) item.name.substring(dot) else ""
                    target = File(target.parentFile, "${base}_restored_${System.currentTimeMillis() % 10000}$ext")
                }
                val moved = trashedFile.renameTo(target) ||
                    (trashedFile.copyRecursively(target, overwrite = true) && trashedFile.deleteRecursively())
                if (!moved) error("Could not restore file bytes to storage")
            }
            fileDao.deleteTrashFile(item.id)
            "Restored ${item.name}"
        }
    }

    suspend fun permanentlyDeleteTrashItem(item: TrashItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            item.trashPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.deleteRecursively()
            }
            fileDao.deleteTrashFile(item.id)
            "Permanently deleted ${item.name}"
        }
    }

    suspend fun shredTrashItem(item: TrashItem, opsManager: FileOperationsManager): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                item.trashPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) opsManager.secureShredFile(f).getOrThrow()
                }
                fileDao.deleteTrashFile(item.id)
                "Securely shredded ${item.name} (3-pass overwrite)"
            }
        }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val entries = fileDao.getTrashFilesOnce()
        entries.forEach { entity ->
            entity.trashPath?.let { path ->
                val f = File(path)
                if (f.exists()) f.deleteRecursively()
            }
        }
        fileDao.clearTrash()
        entries.size
    }

    suspend fun inspectFileProperties(item: FileItem): FileProperties = withContext(Dispatchers.IO) {
        val diskFile = if (!item.isCloud && !item.path.startsWith("content://")) File(item.path) else null
        val existsLocally = diskFile != null && diskFile.exists()
        val exactBytes = if (existsLocally && diskFile != null) {
            if (diskFile.isDirectory) computeSizeRecursively(diskFile) else diskFile.length()
        } else {
            item.size
        }
        val isReadable = (existsLocally && diskFile != null && diskFile.canRead()) || item.contentUri != null
        val isWritable = existsLocally && diskFile != null && diskFile.canWrite()
        val isHidden = if (existsLocally && diskFile != null) diskFile.isHidden else item.name.startsWith(".")
        val childCount = if (existsLocally && diskFile != null && diskFile.isDirectory) {
            diskFile.listFiles()?.size ?: 0
        } else {
            null
        }

        val (md5, isMetadataHash) = when {
            existsLocally && diskFile != null && diskFile.isFile && diskFile.canRead() ->
                computeFileMd5(diskFile) to false
            item.contentUri != null ->
                computeUriMd5(Uri.parse(item.contentUri)) to false
            else ->
                computeTextMd5("${item.path}|${item.size}|${item.lastModified}") to true
        }

        var resolution: String? = null
        var megapixels: String? = null
        var durationFormatted: String? = null
        var bitrateFormatted: String? = null
        val exifList = mutableListOf<ExifEntry>()

        if (existsLocally && diskFile != null && diskFile.isFile && diskFile.canRead()) {
            when {
                item.mimeType.startsWith("image/") -> {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(diskFile.absolutePath, opts)
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            resolution = "${opts.outWidth} × ${opts.outHeight} px"
                            val mp = (opts.outWidth.toDouble() * opts.outHeight.toDouble()) / 1_000_000.0
                            megapixels = String.format(Locale.getDefault(), "%.2f MP", mp)
                        }
                    }
                    runCatching {
                        val exif = ExifInterface(diskFile.absolutePath)
                        fun addIfPresent(label: String, tag: String) {
                            val v = exif.getAttribute(tag)
                            if (!v.isNullOrBlank()) exifList.add(ExifEntry(label, v))
                        }
                        addIfPresent("Camera Make", ExifInterface.TAG_MAKE)
                        addIfPresent("Camera Model", ExifInterface.TAG_MODEL)
                        addIfPresent("Date Taken", ExifInterface.TAG_DATETIME)
                        addIfPresent("Orientation", ExifInterface.TAG_ORIENTATION)
                        addIfPresent("Focal Length", ExifInterface.TAG_FOCAL_LENGTH)
                        addIfPresent("Aperture", ExifInterface.TAG_F_NUMBER)
                        addIfPresent("Exposure Time", ExifInterface.TAG_EXPOSURE_TIME)
                        addIfPresent("ISO", ExifInterface.TAG_ISO_SPEED_RATINGS)
                        addIfPresent("Flash", ExifInterface.TAG_FLASH)
                        addIfPresent("White Balance", ExifInterface.TAG_WHITE_BALANCE)
                        val lat = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
                        val lon = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
                        if (!lat.isNullOrBlank() && !lon.isNullOrBlank()) {
                            val latRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF).orEmpty()
                            val lonRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF).orEmpty()
                            exifList.add(ExifEntry("GPS Coordinates", "$lat $latRef, $lon $lonRef"))
                        }
                    }
                }
                item.mimeType.startsWith("video/") || item.mimeType.startsWith("audio/") -> {
                    val retriever = MediaMetadataRetriever()
                    runCatching {
                        retriever.setDataSource(diskFile.absolutePath)
                        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                        if (width != null && height != null && width > 0 && height > 0) {
                            resolution = "$width × $height px"
                        }
                        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        if (durMs != null && durMs > 0L) {
                            val totalSec = durMs / 1000L
                            durationFormatted = String.format(Locale.getDefault(), "%d:%02d", totalSec / 60L, totalSec % 60L)
                        }
                        val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                        if (bitrate != null && bitrate > 0L) {
                            bitrateFormatted = "${bitrate / 1000L} kbps"
                        }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let {
                            exifList.add(ExifEntry("Artist", it))
                        }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let {
                            exifList.add(ExifEntry("Album", it))
                        }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.takeIf { it.isNotBlank() }?.let {
                            exifList.add(ExifEntry("Container MIME", it))
                        }
                    }
                    runCatching { retriever.release() }
                }
            }
        }

        FileProperties(
            file = item,
            existsLocally = existsLocally,
            isReadable = isReadable,
            isWritable = isWritable,
            isHidden = isHidden,
            exactBytes = exactBytes,
            md5Checksum = md5,
            isMetadataHash = isMetadataHash,
            resolution = resolution,
            megapixels = megapixels,
            durationFormatted = durationFormatted,
            bitrateFormatted = bitrateFormatted,
            exifEntries = exifList,
            childCount = childCount
        )
    }

    private fun computeFileMd5(file: File): String {
        return runCatching {
            val md = MessageDigest.getInstance("MD5")
            BufferedInputStream(FileInputStream(file)).use { bis ->
                val buf = ByteArray(16_384)
                var read = bis.read(buf)
                while (read != -1) {
                    md.update(buf, 0, read)
                    read = bis.read(buf)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Unavailable")
    }

    private fun computeUriMd5(uri: Uri): String {
        return runCatching {
            val md = MessageDigest.getInstance("MD5")
            context.contentResolver.openInputStream(uri)?.use { ins ->
                val buf = ByteArray(16_384)
                var read = ins.read(buf)
                while (read != -1) {
                    md.update(buf, 0, read)
                    read = ins.read(buf)
                }
            } ?: return "Unavailable"
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Unavailable")
    }

    private fun computeTextMd5(text: String): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun computeSizeRecursively(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        return file.listFiles()?.sumOf { computeSizeRecursively(it) } ?: 0L
    }

    fun getReadableUri(item: FileItem): Uri? {
        if (!item.contentUri.isNullOrBlank()) return Uri.parse(item.contentUri)
        if (item.path.startsWith("content://")) return Uri.parse(item.path)
        if (item.isCloud || item.isDirectory) return null
        val file = File(item.path)
        if (!file.exists() || !file.canRead()) return null
        val authority = "${context.packageName}.fileprovider"
        return runCatching {
            FileProvider.getUriForFile(context, authority, file)
        }.getOrNull()
    }

    fun buildOpenWithExternalIntent(item: FileItem): Intent? {
        val uri = getReadableUri(item) ?: return null
        val mime = item.mimeType.takeIf { it.isNotBlank() && it != "inode/directory" } ?: "*/*"
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(items: List<FileItem>): Intent {
        val shareUris = ArrayList<Uri>()
        items.forEach { item ->
            getReadableUri(item)?.let { shareUris.add(it) }
        }

        return if (shareUris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.firstOrNull()?.mimeType?.takeIf { it != "inode/directory" } ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, shareUris.first())
                clipData = ClipData.newRawUri("Shared file", shareUris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else if (shareUris.size > 1) {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, shareUris)
                val clip = ClipData.newRawUri("Shared files", shareUris.first())
                shareUris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val summary = items.joinToString("\n") { "• ${it.name} (${formatBytes(it.size)})" }
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, summary)
            }
        }
    }

    suspend fun computeStorageBreakdown(forceFullScan: Boolean = false): StorageBreakdown = withContext(Dispatchers.IO) {
        val indexedFiles = if (forceFullScan || fileDao.getIndexedCount() == 0) {
            performFullIndexToDb()
        } else {
            val starredSet = fileDao.getStarredPathsSet()
            fileDao.getIndexedFilesOnce().map { it.toFileItem(it.path in starredSet) }
        }
        buildStorageBreakdownFromFiles(indexedFiles)
    }

    fun buildStorageBreakdownFromFiles(indexedFiles: List<FileItem>): StorageBreakdown {
        val (totalBytes, usedBytes, freeBytes) = readDeviceStorageStats()
        val hasFullAccess = StoragePermissionHelper.hasFullStorageAccess(context)

        val imagesList = mutableListOf<FileItem>()
        val videosList = mutableListOf<FileItem>()
        val audioList = mutableListOf<FileItem>()
        val docsList = mutableListOf<FileItem>()
        val appsList = mutableListOf<FileItem>()
        val archivesList = mutableListOf<FileItem>()
        val othersList = mutableListOf<FileItem>()

        indexedFiles.forEach { item ->
            when (item.category) {
                FileCategory.IMAGES -> imagesList.add(item)
                FileCategory.VIDEOS -> videosList.add(item)
                FileCategory.AUDIO -> audioList.add(item)
                FileCategory.DOCUMENTS -> docsList.add(item)
                FileCategory.APPS -> appsList.add(item)
                FileCategory.ARCHIVES -> archivesList.add(item)
                else -> othersList.add(item)
            }
        }

        val imagesBytes = imagesList.sumOf { it.size }
        val videosBytes = videosList.sumOf { it.size }
        val audioBytes = audioList.sumOf { it.size }
        val docsBytes = docsList.sumOf { it.size }
        val appsBytes = appsList.sumOf { it.size }
        val archivesBytes = archivesList.sumOf { it.size }
        val othersBytes = othersList.sumOf { it.size }

        val indexedTotal = imagesBytes + videosBytes + audioBytes + docsBytes + appsBytes + archivesBytes + othersBytes
        val chartDenom = indexedTotal.coerceAtLeast(1L)
        val systemBytes = (usedBytes - indexedTotal).coerceAtLeast(0L)

        val stats = listOf(
            StorageCategoryStat(
                bucket = StorageBucket.VIDEOS,
                label = "Videos",
                bytes = videosBytes,
                fileCount = videosList.size,
                fraction = (videosBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.VIDEOS,
                files = videosList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.IMAGES,
                label = "Images",
                bytes = imagesBytes,
                fileCount = imagesList.size,
                fraction = (imagesBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.IMAGES,
                files = imagesList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.AUDIO,
                label = "Audio",
                bytes = audioBytes,
                fileCount = audioList.size,
                fraction = (audioBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.AUDIO,
                files = audioList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.DOCUMENTS,
                label = "Documents",
                bytes = docsBytes,
                fileCount = docsList.size,
                fraction = (docsBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.DOCUMENTS,
                files = docsList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.APPS,
                label = "Apps (APK)",
                bytes = appsBytes,
                fileCount = appsList.size,
                fraction = (appsBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.APPS,
                files = appsList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.ARCHIVES,
                label = "Archives",
                bytes = archivesBytes,
                fileCount = archivesList.size,
                fraction = (archivesBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.ARCHIVES,
                files = archivesList.sortedByDescending { it.size }
            ),
            StorageCategoryStat(
                bucket = StorageBucket.OTHERS,
                label = "Other Files",
                bytes = othersBytes,
                fileCount = othersList.size,
                fraction = (othersBytes.toFloat() / chartDenom).coerceIn(0f, 1f),
                linkedCategory = FileCategory.ALL,
                files = othersList.sortedByDescending { it.size }
            )
        )

        return StorageBreakdown(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            indexedUserBytes = indexedTotal,
            systemAndAppsBytes = systemBytes,
            categories = stats,
            allIndexedFiles = indexedFiles,
            hasFullAccess = hasFullAccess,
            isEstimatedBreakdown = !hasFullAccess
        )
    }

    private fun readDeviceStorageStats(): Triple<Long, Long, Long> {
        return runCatching {
            val target = Environment.getExternalStorageDirectory()
            val stat = StatFs(if (target.exists()) target.absolutePath else Environment.getDataDirectory().absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            Triple(total, used, free)
        }.getOrElse {
            runCatching {
                val stat = StatFs(Environment.getDataDirectory().absolutePath)
                val total = stat.totalBytes
                val free = stat.availableBytes
                Triple(total, (total - free).coerceAtLeast(0L), free)
            }.getOrDefault(Triple(0L, 0L, 0L))
        }
    }

    private fun isDocumentMime(mime: String, ext: String): Boolean {
        return mime.contains("pdf") ||
            mime.contains("document") ||
            mime.contains("msword") ||
            mime.contains("powerpoint") ||
            mime.contains("presentation") ||
            mime.contains("sheet") ||
            mime.contains("excel") ||
            mime.startsWith("text/") ||
            mime == "application/json" ||
            mime == "application/xml" ||
            ext in setOf(
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf",
                "txt", "md", "markdown", "csv", "log", "json", "xml", "html", "htm", "yaml", "yml",
                "kt", "kts", "java", "py", "js", "ts", "css", "sql", "sh", "toml", "ini", "cfg"
            )
    }

    fun getMimeType(file: File): String {
        if (file.isDirectory) return "inode/directory"
        return guessMimeFromName(file.name)
    }

    fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png", "webp", "gif", "bmp" -> "image/$ext"
            "heic", "heif" -> "image/heif"
            "svg" -> "image/svg+xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "aac" -> "audio/aac"
            "m4a" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "md", "markdown", "mdx" -> "text/markdown"
            "json" -> "application/json"
            "xml" -> "text/xml"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "txt", "log", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "css", "scss", "sql", "yaml", "yml", "sh", "toml", "ini", "cfg", "c", "cpp", "h", "go", "rs", "swift", "php", "rb" -> "text/plain"
            "zip", "jar", "aar", "cbz" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "apk" -> "application/vnd.android.package-archive"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun getCategoryFromMime(mime: String, name: String): FileCategory {
        val m = mime.lowercase(Locale.US)
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            m.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg") -> FileCategory.IMAGES
            m.startsWith("video/") || ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v") -> FileCategory.VIDEOS
            m.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus") -> FileCategory.AUDIO
            m.contains("android.package-archive") || ext == "apk" -> FileCategory.APPS
            m.contains("zip") || m.contains("rar") || m.contains("7z") || m.contains("tar") || m.contains("gzip") || m.contains("compressed") || ext in setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "jar") -> FileCategory.ARCHIVES
            isDocumentMime(m, ext) -> FileCategory.DOCUMENTS
            else -> FileCategory.ALL
        }
    }

    private fun formatBytes(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt().coerceAtMost(units.lastIndex)
        return String.format(Locale.getDefault(), "%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }

    companion object {
        private val TEXT_INDEX_EXTENSIONS = setOf(
            "txt", "md", "markdown", "json", "xml", "csv", "log", "kt", "kts", "java",
            "py", "js", "jsx", "ts", "tsx", "html", "css", "yaml", "yml", "toml", "sh", "sql", "ini", "cfg"
        )
    }
}
