package com.example.data.cloud

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class DriveAccountInfo(
    val email: String,
    val displayName: String,
    val quotaUsedBytes: Long,
    val quotaLimitBytes: Long
)

data class DriveFolderBreadcrumb(
    val id: String,
    val name: String
)

class GoogleDriveRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val syncDir: File
        get() = File(context.filesDir, "drive_sync").apply { mkdirs() }

    suspend fun fetchAccountAndQuota(accessToken: String): Result<DriveAccountInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress),storageQuota(usage,limit)")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    val body = res.body?.string().orEmpty()
                    if (!res.isSuccessful) error(parseApiError(res.code, body))
                    val json = JSONObject(body)
                    val user = json.optJSONObject("user") ?: JSONObject()
                    val quota = json.optJSONObject("storageQuota") ?: JSONObject()
                    DriveAccountInfo(
                        email = user.optString("emailAddress", "Connected account"),
                        displayName = user.optString("displayName", ""),
                        quotaUsedBytes = quota.optString("usage", "0").toLongOrNull() ?: 0L,
                        quotaLimitBytes = quota.optString("limit", "0").toLongOrNull() ?: 0L
                    )
                }
            }
        }

    suspend fun listFiles(
        accessToken: String,
        folderId: String = "root",
        searchQuery: String = ""
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeFolder = folderId.replace("'", "\\'")
            val q = if (searchQuery.isNotBlank()) {
                val escaped = searchQuery.trim().replace("'", "\\'")
                "name contains '$escaped' and trashed = false"
            } else {
                "'$safeFolder' in parents and trashed = false"
            }
            val encodedQ = URLEncoder.encode(q, "UTF-8")
            val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime,thumbnailLink)", "UTF-8")
            val orderBy = URLEncoder.encode("folder,name", "UTF-8")
            val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=$fields&orderBy=$orderBy&pageSize=100"

            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) error(parseApiError(res.code, body))
                val arr = JSONObject(body).optJSONArray("files") ?: return@use emptyList()
                val items = ArrayList<FileItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name", "Untitled")
                    val mime = obj.optString("mimeType", "application/octet-stream")
                    val isFolder = mime == FOLDER_MIME
                    val size = obj.optString("size", "0").toLongOrNull() ?: 0L
                    val mod = parseIsoTime(obj.optString("modifiedTime"))
                    val thumb = obj.optString("thumbnailLink").takeIf { it.isNotBlank() }
                    items.add(
                        FileItem(
                            id = "gdrive_$id",
                            name = name,
                            path = "gdrive://$id/$name",
                            size = size,
                            lastModified = mod,
                            mimeType = if (isFolder) "inode/directory" else mime,
                            isDirectory = isFolder,
                            isCloud = true,
                            cloudId = id,
                            category = categoryForMime(mime, name),
                            thumbnailUri = thumb
                        )
                    )
                }
                items
            }
        }
    }

    suspend fun downloadFile(accessToken: String, item: FileItem): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cloudId = item.cloudId ?: error("Missing Google Drive file ID")
                val isGoogleWorkspaceDoc = item.mimeType.startsWith("application/vnd.google-apps.")
                val url = if (isGoogleWorkspaceDoc) {
                    "https://www.googleapis.com/drive/v3/files/$cloudId/export?mimeType=application/pdf"
                } else {
                    "https://www.googleapis.com/drive/v3/files/$cloudId?alt=media"
                }
                val safeName = item.name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
                    .let { if (isGoogleWorkspaceDoc && !it.endsWith(".pdf", true)) "$it.pdf" else it }
                val dest = File(syncDir, safeName)
                val basePrefix = syncDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
                if (!dest.canonicalPath.startsWith(basePrefix)) error("Invalid filename")

                val req = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        val errBody = res.body?.string().orEmpty()
                        error(parseApiError(res.code, errBody))
                    }
                    val stream = res.body?.byteStream() ?: error("Empty download response")
                    FileOutputStream(dest).use { fos -> stream.copyTo(fos) }
                }
                dest
            }
        }

    suspend fun uploadUri(
        accessToken: String,
        uri: Uri,
        parentFolderId: String = "root"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "upload_${System.currentTimeMillis()}"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) displayName = c.getString(idx)
                }
            }
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected file bytes")

            val metadata = JSONObject().apply {
                put("name", displayName)
                if (parentFolderId != "root") {
                    put("parents", org.json.JSONArray().put(parentFolderId))
                }
            }.toString()

            val body = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(bytes.toRequestBody(mime.toMediaTypeOrNull()))
                .build()

            val req = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name")
                .addHeader("Authorization", "Bearer $accessToken")
                .post(body)
                .build()

            client.newCall(req).execute().use { res ->
                val resBody = res.body?.string().orEmpty()
                if (!res.isSuccessful) error(parseApiError(res.code, resBody))
                "Uploaded $displayName to Google Drive"
            }
        }
    }

    suspend fun createFolder(
        accessToken: String,
        name: String,
        parentFolderId: String = "root"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val metadata = JSONObject().apply {
                put("name", name.trim())
                put("mimeType", FOLDER_MIME)
                if (parentFolderId != "root") {
                    put("parents", org.json.JSONArray().put(parentFolderId))
                }
            }.toString()
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?fields=id,name")
                .addHeader("Authorization", "Bearer $accessToken")
                .post(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val resBody = res.body?.string().orEmpty()
                if (!res.isSuccessful) error(parseApiError(res.code, resBody))
                "Created folder \"$name\""
            }
        }
    }

    suspend fun trashFile(accessToken: String, cloudId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = """{"trashed":true}""".toRequestBody("application/json; charset=UTF-8".toMediaType())
                val req = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/$cloudId")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .patch(body)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error(parseApiError(res.code, res.body?.string().orEmpty()))
                }
            }
        }

    private fun parseApiError(code: Int, body: String): String {
        val msg = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()
        return if (!msg.isNullOrBlank()) "Drive API ($code): $msg" else "Google Drive returned HTTP $code"
    }

    private fun parseIsoTime(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)?.time ?: 0L
        }.getOrElse {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time ?: 0L
            }.getOrDefault(0L)
        }
    }

    private fun categoryForMime(mime: String, name: String): FileCategory {
        val m = mime.lowercase(Locale.US)
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            m.startsWith("image/") -> FileCategory.IMAGES
            m.startsWith("video/") -> FileCategory.VIDEOS
            m.startsWith("audio/") -> FileCategory.AUDIO
            m.contains("android.package-archive") || ext == "apk" -> FileCategory.APPS
            m.contains("zip") || m.contains("rar") || m.contains("tar") || m.contains("compressed") -> FileCategory.ARCHIVES
            m.contains("pdf") || m.contains("document") || m.contains("sheet") || m.contains("presentation") || m.contains("google-apps") || m.startsWith("text/") -> FileCategory.DOCUMENTS
            else -> FileCategory.CLOUD
        }
    }

    companion object {
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
