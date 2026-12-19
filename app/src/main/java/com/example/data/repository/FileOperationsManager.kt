package com.example.data.repository

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.FileItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.SecureRandom

enum class ClipboardOp { COPY, MOVE }
enum class ConflictPolicy { KEEP_BOTH, REPLACE, SKIP }

data class FileClipboard(
    val operation: ClipboardOp,
    val items: List<FileItem>
)

data class RenamePreview(
    val item: FileItem,
    val newName: String,
    val changed: Boolean,
    val error: String? = null
)

data class OpResult(
    val processedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val createdPaths: List<String> = emptyList(),
    val movedPairs: List<Pair<String, String>> = emptyList(),
    val message: String
)

class FileOperationsManager(private val context: Context) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureNotificationChannel()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_FILE_OPS,
                "File Operations",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress updates for copy, move, archive, and shred operations"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun showProgressNotification(id: Int, title: String, subtitle: String, current: Int, total: Int) {
        runCatching {
            val builder = NotificationCompat.Builder(context, CHANNEL_FILE_OPS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(total.coerceAtLeast(1), current, total <= 0)
            notificationManager.notify(id, builder.build())
        }
    }

    private fun dismissNotification(id: Int) {
        runCatching { notificationManager.cancel(id) }
    }

    suspend fun createFolder(parentDir: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sanitizeName(name) ?: error("Invalid folder name.")
            val dir = File(parentDir, clean)
            if (dir.exists()) error("Folder \"$clean\" already exists.")
            if (!dir.mkdirs()) error("Could not create folder (check storage permission).")
            dir
        }
    }

    suspend fun createFile(parentDir: String, name: String, initialContent: String = ""): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = sanitizeName(name) ?: error("Invalid file name.")
                val file = File(parentDir, clean)
                if (file.exists()) error("File \"$clean\" already exists.")
                file.parentFile?.mkdirs()
                if (!file.createNewFile()) error("Could not create file.")
                if (initialContent.isNotEmpty()) {
                    file.writeText(initialContent, Charsets.UTF_8)
                }
                file
            }
        }

    suspend fun renameSingle(item: FileItem, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sanitizeName(newName) ?: error("Invalid name.")
            val src = File(item.path)
            if (!src.exists()) error("Source item no longer exists.")
            val dst = File(src.parentFile, clean)
            if (dst.absolutePath == src.absolutePath) return@runCatching src
            if (dst.exists()) error("\"$clean\" already exists.")
            if (!src.renameTo(dst)) error("Rename failed.")
            dst
        }
    }

    fun previewBatchRegexRename(
        items: List<FileItem>,
        regexPattern: String,
        replacement: String,
        useRegex: Boolean
    ): List<RenamePreview> {
        val compiled = if (useRegex && regexPattern.isNotEmpty()) {
            runCatching { Regex(regexPattern) }.getOrNull()
        } else null

        if (useRegex && regexPattern.isNotEmpty() && compiled == null) {
            return items.map { RenamePreview(it, it.name, false, error = "Invalid regex") }
        }

        return items.map { item ->
            val updated = runCatching {
                when {
                    regexPattern.isEmpty() -> item.name
                    useRegex && compiled != null -> item.name.replace(compiled, replacement)
                    else -> item.name.replace(regexPattern, replacement)
                }
            }.getOrDefault(item.name)
            val safe = sanitizeName(updated)
            when {
                safe == null -> RenamePreview(item, updated, false, error = "Invalid name")
                safe == item.name -> RenamePreview(item, safe, false)
                else -> RenamePreview(item, safe, true)
            }
        }
    }

    suspend fun executeBatchRename(previews: List<RenamePreview>): OpResult = withContext(Dispatchers.IO) {
        var processed = 0
        var skipped = 0
        var failed = 0
        val movedPairs = mutableListOf<Pair<String, String>>()

        previews.forEach { p ->
            currentCoroutineContext().ensureActive()
            if (!p.changed || p.error != null) {
                skipped++
                return@forEach
            }
            renameSingle(p.item, p.newName)
                .onSuccess { dst ->
                    processed++
                    movedPairs.add(p.item.path to dst.absolutePath)
                }
                .onFailure { failed++ }
        }
        OpResult(
            processedCount = processed,
            skippedCount = skipped,
            failedCount = failed,
            movedPairs = movedPairs,
            message = "Renamed $processed item(s)" +
                if (failed > 0) " ($failed failed)" else ""
        )
    }

    suspend fun pasteItems(
        clipboard: FileClipboard,
        destinationDir: String,
        conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        onProgress: (current: Int, total: Int, name: String) -> Unit = { _, _, _ -> }
    ): OpResult = withContext(Dispatchers.IO) {
        val dstRoot = File(destinationDir)
        if (!dstRoot.exists() && !dstRoot.mkdirs()) {
            return@withContext OpResult(0, 0, clipboard.items.size, message = "Destination folder is not writable.")
        }

        val notifId = NOTIF_ID_PASTE
        val total = clipboard.items.size
        var processed = 0
        var skipped = 0
        var failed = 0
        val created = mutableListOf<String>()
        val moved = mutableListOf<Pair<String, String>>()
        val label = if (clipboard.operation == ClipboardOp.MOVE) "Moving files" else "Copying files"

        try {
            clipboard.items.forEachIndexed { idx, item ->
                currentCoroutineContext().ensureActive()
                onProgress(idx + 1, total, item.name)
                showProgressNotification(notifId, label, "${idx + 1}/$total · ${item.name}", idx, total)

                runCatching {
                    val targetCandidate = File(dstRoot, item.name)
                    val target = resolveConflictTarget(targetCandidate, conflictPolicy)
                        ?: run {
                            skipped++
                            return@runCatching
                        }

                    // If source is a local file/dir
                    val srcFile = File(item.path)
                    if (!item.path.startsWith("content://") && srcFile.exists()) {
                        if (clipboard.operation == ClipboardOp.MOVE && srcFile.canonicalPath == target.canonicalPath) {
                            skipped++
                            return@runCatching
                        }
                        if (srcFile.isDirectory && target.canonicalPath.startsWith(srcFile.canonicalPath + File.separator)) {
                            error("Cannot copy/move a folder into itself.")
                        }
                        if (clipboard.operation == ClipboardOp.MOVE && srcFile.renameTo(target)) {
                            moved.add(srcFile.absolutePath to target.absolutePath)
                            created.add(target.absolutePath)
                            processed++
                            return@runCatching
                        }
                        copyRecursive(srcFile, target)
                        if (clipboard.operation == ClipboardOp.MOVE) {
                            deleteRecursive(srcFile)
                            moved.add(srcFile.absolutePath to target.absolutePath)
                        }
                        created.add(target.absolutePath)
                        processed++
                    } else if (!item.contentUri.isNullOrBlank() || item.path.startsWith("content://")) {
                        // Copy from SAF/Content URI to local destination
                        val uri = Uri.parse(item.contentUri ?: item.path)
                        val doc = DocumentFile.fromSingleUri(context, uri)
                        if (doc?.isDirectory == true) {
                            error("Folder copy from SAF URI requires opening inside volume.")
                        }
                        context.contentResolver.openInputStream(uri)?.use { ins ->
                            FileOutputStream(target).use { fos ->
                                ins.copyTo(fos, bufferSize = 64 * 1024)
                            }
                        } ?: error("Cannot open source stream.")
                        created.add(target.absolutePath)
                        processed++
                    } else {
                        error("Source not accessible.")
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    failed++
                }
            }
        } finally {
            dismissNotification(notifId)
        }

        val verb = if (clipboard.operation == ClipboardOp.MOVE) "Moved" else "Copied"
        OpResult(
            processedCount = processed,
            skippedCount = skipped,
            failedCount = failed,
            createdPaths = created,
            movedPairs = moved,
            message = "$verb $processed item(s)" +
                (if (skipped > 0) ", skipped $skipped" else "") +
                (if (failed > 0) ", failed $failed" else "")
        )
    }

    /**
     * Securely shreds a file using a 3-pass overwrite (0x00, 0xFF, SecureRandom) + fsync before deleting.
     */
    suspend fun secureShredFile(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!file.exists()) return@runCatching
            if (file.isDirectory) {
                file.listFiles()?.forEach { child ->
                    secureShredFile(child).getOrThrow()
                }
                file.delete()
                return@runCatching
            }
            val length = file.length().coerceAtLeast(0L)
            if (length > 0L) {
                val bufSize = 64 * 1024
                val buffer = ByteArray(bufSize)
                val random = SecureRandom()
                RandomAccessFile(file, "rws").use { raf ->
                    // Pass 1: Zeros
                    overwritePass(raf, length, buffer) { it.fill(0x00) }
                    // Pass 2: Ones
                    overwritePass(raf, length, buffer) { it.fill(0xFF.toByte()) }
                    // Pass 3: Cryptographic random bytes
                    overwritePass(raf, length, buffer) { random.nextBytes(it) }
                    raf.fd.sync()
                }
            }
            // Rename to random obfuscated name before unlink
            val scrambled = File(file.parentFile, ".shred_${System.nanoTime()}")
            val target = if (file.renameTo(scrambled)) scrambled else file
            if (!target.delete()) error("Failed to unlink shredded file.")
        }
    }

    private fun overwritePass(
        raf: RandomAccessFile,
        length: Long,
        buffer: ByteArray,
        fill: (ByteArray) -> Unit
    ) {
        raf.seek(0L)
        var remaining = length
        while (remaining > 0L) {
            fill(buffer)
            val chunk = minOf(remaining, buffer.size.toLong()).toInt()
            raf.write(buffer, 0, chunk)
            remaining -= chunk
        }
    }

    private fun resolveConflictTarget(target: File, policy: ConflictPolicy): File? {
        if (!target.exists()) return target
        return when (policy) {
            ConflictPolicy.SKIP -> null
            ConflictPolicy.REPLACE -> {
                if (target.isDirectory) deleteRecursive(target) else target.delete()
                target
            }
            ConflictPolicy.KEEP_BOTH -> {
                val parent = target.parentFile ?: return target
                val dot = target.name.lastIndexOf('.')
                val base = if (!target.isDirectory && dot > 0) target.name.substring(0, dot) else target.name
                val ext = if (!target.isDirectory && dot > 0) target.name.substring(dot) else ""
                var i = 1
                var candidate = File(parent, "${base}_copy$ext")
                while (candidate.exists()) {
                    i++
                    candidate = File(parent, "${base}_copy$i$ext")
                }
                candidate
            }
        }
    }

    private fun copyRecursive(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { ins ->
                FileOutputStream(dst).use { fos ->
                    ins.copyTo(fos, bufferSize = 64 * 1024)
                }
            }
        }
    }

    private fun deleteRecursive(target: File): Boolean {
        if (target.isDirectory) {
            target.listFiles()?.forEach { deleteRecursive(it) }
        }
        return target.delete()
    }

    private fun sanitizeName(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) return null
        return trimmed
    }

    companion object {
        const val CHANNEL_FILE_OPS = "liquid_files_ops"
        private const val NOTIF_ID_PASTE = 4101
    }
}
