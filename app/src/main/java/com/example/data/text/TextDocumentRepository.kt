package com.example.data.text

import android.content.Context
import android.net.Uri
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object TextDocumentHelper {

    private val markdownExtensions = setOf("md", "markdown", "mdx")
    private val codeExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "json", "xml",
        "html", "htm", "css", "scss", "sql", "yaml", "yml", "sh", "bash",
        "gradle", "toml", "c", "cpp", "h", "hpp", "go", "rs", "swift", "php", "rb"
    )
    private val textExtensions = setOf("txt", "log", "csv", "ini", "cfg", "conf", "env", "properties", "rtf")

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isMarkdown(item: FileItem): Boolean = extensionOf(item.name) in markdownExtensions

    fun isCode(item: FileItem): Boolean = extensionOf(item.name) in codeExtensions

    fun isTextLike(item: FileItem): Boolean {
        val ext = extensionOf(item.name)
        return ext in markdownExtensions || ext in codeExtensions || ext in textExtensions ||
            item.mimeType.startsWith("text/") || item.mimeType == "application/json" || item.mimeType == "application/xml"
    }

    fun isPdf(item: FileItem): Boolean =
        extensionOf(item.name) == "pdf" || item.mimeType == "application/pdf"

    fun isImage(item: FileItem): Boolean =
        item.mimeType.startsWith("image/") || extensionOf(item.name) in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg")

    fun isVideo(item: FileItem): Boolean =
        item.mimeType.startsWith("video/") || extensionOf(item.name) in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v")

    fun isAudio(item: FileItem): Boolean =
        item.mimeType.startsWith("audio/") || extensionOf(item.name) in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus")

    fun isArchive(item: FileItem): Boolean =
        extensionOf(item.name) in setOf("zip", "jar", "aar", "cbz") || item.mimeType == "application/zip"

    fun isApk(item: FileItem): Boolean =
        extensionOf(item.name) == "apk" || item.mimeType == "application/vnd.android.package-archive"

    fun isOfficeOoxml(item: FileItem): Boolean =
        extensionOf(item.name) in setOf("docx", "xlsx", "pptx")

    suspend fun loadContent(context: Context, item: FileItem): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val disk = if (!item.isCloud && !item.path.startsWith("content://")) File(item.path) else null
        if (disk != null && disk.exists() && disk.isFile && disk.canRead()) {
            val capped = runCatching {
                disk.inputStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val buf = CharArray(250_000)
                    val len = reader.read(buf)
                    if (len > 0) String(buf, 0, len) else ""
                }
            }.getOrElse { err ->
                "Unable to read file: ${err.localizedMessage ?: "I/O error"}"
            }
            return@withContext capped to disk.canWrite()
        }

        val uriStr = item.contentUri ?: item.path.takeIf { it.startsWith("content://") }
        if (uriStr != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val buf = CharArray(250_000)
                    val len = reader.read(buf)
                    if (len > 0) String(buf, 0, len) else ""
                } ?: "Unable to open content stream."
            }.getOrElse { err ->
                "Unable to read file: ${err.localizedMessage ?: "I/O error"}"
            }
            return@withContext text to false
        }

        "File is not accessible locally. Grant storage access or download it from Google Drive first." to false
    }

    suspend fun saveContent(context: Context, item: FileItem, content: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val disk = if (!item.isCloud && !item.path.startsWith("content://")) File(item.path) else null
                if (disk != null && disk.exists() && disk.canWrite()) {
                    disk.writeText(content, Charsets.UTF_8)
                    disk
                } else {
                    error("File is read-only or requires storage permission to save changes.")
                }
            }
        }
}
