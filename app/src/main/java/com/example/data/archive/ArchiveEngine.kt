package com.example.data.archive

import android.content.Context
import android.net.Uri
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

data class ArchiveEntryInfo(
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
    val isEncrypted: Boolean = false
)

enum class ArchiveFormat { ZIP, SEVEN_Z, TAR_GZ, GZ, RAR, UNKNOWN }

/**
 * Enhanced archive engine supporting:
 * - ZIP (including AES-256 password-protected create, browse, single-entry extract, and full extract)
 * - 7z (browse, single-entry extract, full extract via Apache Commons Compress + XZ)
 * - TAR.GZ / TGZ (create, browse, single-entry extract, full extract)
 * - GZ (extract)
 * - RAR (header note / graceful external handoff for RAR5)
 */
object ArchiveEngine {

    fun detectFormat(fileName: String): ArchiveFormat {
        val lower = fileName.lowercase(Locale.US)
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            lower.endsWith(".7z") -> ArchiveFormat.SEVEN_Z
            lower.endsWith(".rar") -> ArchiveFormat.RAR
            lower.endsWith(".gz") -> ArchiveFormat.GZ
            lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".aar") || lower.endsWith(".cbz") -> ArchiveFormat.ZIP
            else -> ArchiveFormat.UNKNOWN
        }
    }

    suspend fun listEntries(context: Context, file: FileItem): Result<List<ArchiveEntryInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val format = detectFormat(file.name)
                val localFile = File(file.path).takeIf { it.exists() && it.canRead() }
                when (format) {
                    ArchiveFormat.ZIP -> {
                        if (localFile != null) {
                            val zf = ZipFile(localFile)
                            zf.fileHeaders.take(1000).map { h ->
                                ArchiveEntryInfo(
                                    name = h.fileName,
                                    size = h.uncompressedSize.coerceAtLeast(0L),
                                    isDirectory = h.isDirectory,
                                    isEncrypted = h.isEncrypted
                                )
                            }
                        } else {
                            val list = mutableListOf<ArchiveEntryInfo>()
                            val ins = openStream(context, file) ?: error("Cannot read archive stream.")
                            ZipInputStream(ins.buffered()).use { zis ->
                                var entry = zis.nextEntry
                                while (entry != null && list.size < 1000) {
                                    list.add(ArchiveEntryInfo(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                                    zis.closeEntry()
                                    entry = zis.nextEntry
                                }
                            }
                            list
                        }
                    }
                    ArchiveFormat.SEVEN_Z -> {
                        val f = localFile ?: error("Copy 7z archive to local storage first to inspect.")
                        val list = mutableListOf<ArchiveEntryInfo>()
                        SevenZFile.builder().setFile(f).get().use { sz ->
                            var entry = sz.nextEntry
                            while (entry != null && list.size < 1000) {
                                list.add(ArchiveEntryInfo(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                                entry = sz.nextEntry
                            }
                        }
                        list
                    }
                    ArchiveFormat.TAR_GZ -> {
                        val ins = openStream(context, file) ?: error("Cannot read TAR.GZ stream.")
                        val list = mutableListOf<ArchiveEntryInfo>()
                        TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(ins))).use { tis ->
                            var entry = tis.nextEntry
                            while (entry != null && list.size < 1000) {
                                list.add(ArchiveEntryInfo(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                                entry = tis.nextEntry
                            }
                        }
                        list
                    }
                    ArchiveFormat.GZ -> {
                        val stripped = file.name.removeSuffix(".gz").ifBlank { "output.bin" }
                        listOf(ArchiveEntryInfo(stripped, file.size, false))
                    }
                    ArchiveFormat.RAR -> error("RAR archives can be opened with an external extractor (ZIP/7z/TAR.GZ are extracted natively).")
                    else -> error("Unsupported archive format.")
                }
            }
        }

    suspend fun extractAll(
        context: Context,
        file: FileItem,
        destDir: File,
        password: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            destDir.mkdirs()
            val baseCanonical = destDir.canonicalPath + File.separator
            val format = detectFormat(file.name)
            val localFile = File(file.path).takeIf { it.exists() && it.canRead() }
            var count = 0

            when (format) {
                ArchiveFormat.ZIP -> {
                    if (localFile != null) {
                        val zf = if (!password.isNullOrEmpty()) ZipFile(localFile, password.toCharArray()) else ZipFile(localFile)
                        zf.fileHeaders.forEach { header ->
                            val out = File(destDir, header.fileName)
                            if (!out.canonicalPath.startsWith(baseCanonical)) return@forEach // Zip Slip guard
                            if (header.isDirectory) {
                                out.mkdirs()
                            } else {
                                out.parentFile?.mkdirs()
                                zf.extractFile(header, destDir.absolutePath)
                                count++
                            }
                        }
                    } else {
                        val ins = openStream(context, file) ?: error("Cannot read ZIP stream.")
                        ZipInputStream(ins.buffered()).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                val out = File(destDir, entry.name)
                                if (out.canonicalPath.startsWith(baseCanonical)) {
                                    if (entry.isDirectory) out.mkdirs()
                                    else {
                                        out.parentFile?.mkdirs()
                                        FileOutputStream(out).use { zis.copyTo(it) }
                                        count++
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    }
                }
                ArchiveFormat.SEVEN_Z -> {
                    val f = localFile ?: error("7z archive must be local.")
                    val builder = SevenZFile.builder().setFile(f)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        var entry = sz.nextEntry
                        val buf = ByteArray(32 * 1024)
                        while (entry != null) {
                            val out = File(destDir, entry.name)
                            if (out.canonicalPath.startsWith(baseCanonical)) {
                                if (entry.isDirectory) out.mkdirs()
                                else {
                                    out.parentFile?.mkdirs()
                                    FileOutputStream(out).use { fos ->
                                        var r = sz.read(buf)
                                        while (r != -1) {
                                            fos.write(buf, 0, r)
                                            r = sz.read(buf)
                                        }
                                    }
                                    count++
                                }
                            }
                            entry = sz.nextEntry
                        }
                    }
                }
                ArchiveFormat.TAR_GZ -> {
                    val ins = openStream(context, file) ?: error("Cannot read TAR.GZ stream.")
                    TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(ins))).use { tis ->
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val out = File(destDir, entry.name)
                            if (out.canonicalPath.startsWith(baseCanonical)) {
                                if (entry.isDirectory) out.mkdirs()
                                else {
                                    out.parentFile?.mkdirs()
                                    FileOutputStream(out).use { tis.copyTo(it) }
                                    count++
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
                ArchiveFormat.GZ -> {
                    val ins = openStream(context, file) ?: error("Cannot read GZ stream.")
                    val outName = file.name.removeSuffix(".gz").ifBlank { "extracted_file" }
                    val out = File(destDir, outName)
                    GzipCompressorInputStream(BufferedInputStream(ins)).use { gis ->
                        FileOutputStream(out).use { gis.copyTo(it) }
                    }
                    count = 1
                }
                else -> error("Unsupported format for extraction.")
            }
            count
        }
    }

    suspend fun extractSingleEntry(
        context: Context,
        file: FileItem,
        entryName: String,
        destDir: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destDir.mkdirs()
            val baseCanonical = destDir.canonicalPath + File.separator
            val safeName = entryName.substringAfterLast('/').ifBlank { "entry" }
            val targetOut = File(destDir, safeName)
            if (!targetOut.canonicalPath.startsWith(baseCanonical)) error("Unsafe archive path.")

            val format = detectFormat(file.name)
            val localFile = File(file.path).takeIf { it.exists() && it.canRead() }
            when (format) {
                ArchiveFormat.ZIP -> {
                    if (localFile != null) {
                        val zf = if (!password.isNullOrEmpty()) ZipFile(localFile, password.toCharArray()) else ZipFile(localFile)
                        val header = zf.getFileHeader(entryName) ?: error("Entry not found.")
                        zf.getInputStream(header).use { ins ->
                            FileOutputStream(targetOut).use { ins.copyTo(it) }
                        }
                    } else {
                        val ins = openStream(context, file) ?: error("Cannot read stream.")
                        var found = false
                        ZipInputStream(ins.buffered()).use { zis ->
                            var e = zis.nextEntry
                            while (e != null) {
                                if (e.name == entryName) {
                                    FileOutputStream(targetOut).use { zis.copyTo(it) }
                                    found = true
                                    break
                                }
                                zis.closeEntry()
                                e = zis.nextEntry
                            }
                        }
                        if (!found) error("Entry not found.")
                    }
                }
                ArchiveFormat.TAR_GZ -> {
                    val ins = openStream(context, file) ?: error("Cannot read stream.")
                    var found = false
                    TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(ins))).use { tis ->
                        var e = tis.nextEntry
                        while (e != null) {
                            if (e.name == entryName) {
                                FileOutputStream(targetOut).use { tis.copyTo(it) }
                                found = true
                                break
                            }
                            e = tis.nextEntry
                        }
                    }
                    if (!found) error("Entry not found.")
                }
                ArchiveFormat.SEVEN_Z -> {
                    val f = localFile ?: error("7z archive must be local.")
                    val builder = SevenZFile.builder().setFile(f)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    var found = false
                    builder.get().use { sz ->
                        var e = sz.nextEntry
                        val buf = ByteArray(32 * 1024)
                        while (e != null) {
                            if (e.name == entryName) {
                                FileOutputStream(targetOut).use { fos ->
                                    var r = sz.read(buf)
                                    while (r != -1) {
                                        fos.write(buf, 0, r)
                                        r = sz.read(buf)
                                    }
                                }
                                found = true
                                break
                            }
                            e = sz.nextEntry
                        }
                    }
                    if (!found) error("Entry not found.")
                }
                else -> error("Single-entry extract unsupported for this archive.")
            }
            targetOut
        }
    }

    suspend fun createEncryptedZip(
        sources: List<File>,
        outputFile: File,
        password: String?
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val zf = if (!password.isNullOrEmpty()) ZipFile(outputFile, password.toCharArray()) else ZipFile(outputFile)
            val params = ZipParameters().apply {
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            sources.forEach { src ->
                if (src.isDirectory) zf.addFolder(src, params)
                else if (src.isFile) zf.addFile(src, params)
            }
            outputFile
        }
    }

    suspend fun createTarGz(sources: List<File>, outputFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                TarArchiveOutputStream(GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile)))).use { tos ->
                    tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    sources.forEach { src -> addFileToTar(tos, src, src.name) }
                }
                outputFile
            }
        }

    private fun addFileToTar(tos: TarArchiveOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                addFileToTar(tos, child, "$entryName/${child.name}")
            }
        } else if (file.isFile) {
            val entry = TarArchiveEntry(file, entryName)
            tos.putArchiveEntry(entry)
            FileInputStream(file).use { it.copyTo(tos) }
            tos.closeArchiveEntry()
        }
    }

    private fun openStream(context: Context, file: FileItem): InputStream? {
        if (!file.contentUri.isNullOrBlank()) {
            return runCatching { context.contentResolver.openInputStream(Uri.parse(file.contentUri)) }.getOrNull()
        }
        if (file.path.startsWith("content://")) {
            return runCatching { context.contentResolver.openInputStream(Uri.parse(file.path)) }.getOrNull()
        }
        val f = File(file.path)
        return if (f.exists() && f.canRead()) runCatching { f.inputStream() }.getOrNull() else null
    }
}
