package com.example.data.cloud

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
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
import javax.xml.parsers.DocumentBuilderFactory

enum class CloudProvider(val displayName: String, val key: String) {
    GOOGLE_DRIVE("Google Drive", "google_drive"),
    ONEDRIVE("OneDrive", "onedrive"),
    DROPBOX("Dropbox", "dropbox"),
    GOOGLE_PHOTOS("Google Photos", "google_photos"),
    NEXTCLOUD("Nextcloud / WebDAV", "nextcloud")
}

data class MultiCloudConfig(
    val serverUrl: String = "",
    val username: String = "",
    val accessTokenOrPassword: String = ""
)

/**
 * Real REST/WebDAV clients for OneDrive (Microsoft Graph), Dropbox (API v2),
 * Google Photos Library API (readonly), and Nextcloud / generic WebDAV.
 */
class MultiCloudClients(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val cacheDir: File
        get() = File(context.cacheDir, "cloud_cache").apply { mkdirs() }

    suspend fun listFiles(
        provider: CloudProvider,
        config: MultiCloudConfig,
        folderPathOrId: String = ""
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        when (provider) {
            CloudProvider.ONEDRIVE -> listOneDrive(config.accessTokenOrPassword, folderPathOrId)
            CloudProvider.DROPBOX -> listDropbox(config.accessTokenOrPassword, folderPathOrId)
            CloudProvider.GOOGLE_PHOTOS -> listGooglePhotos(config.accessTokenOrPassword)
            CloudProvider.NEXTCLOUD -> listWebDav(config, folderPathOrId)
            CloudProvider.GOOGLE_DRIVE -> Result.success(emptyList())
        }
    }

    suspend fun downloadFile(
        provider: CloudProvider,
        config: MultiCloudConfig,
        item: FileItem
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = item.name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            val dest = File(cacheDir, "${provider.key}_$safeName")
            val token = config.accessTokenOrPassword.trim()
            if (token.isEmpty() && provider != CloudProvider.NEXTCLOUD) {
                error("Connect ${provider.displayName} with an access token first.")
            }
            val req: Request = when (provider) {
                CloudProvider.ONEDRIVE -> {
                    val id = item.cloudId ?: error("Missing OneDrive item ID.")
                    Request.Builder()
                        .url("https://graph.microsoft.com/v1.0/me/drive/items/$id/content")
                        .addHeader("Authorization", "Bearer $token")
                        .get()
                        .build()
                }
                CloudProvider.DROPBOX -> {
                    val arg = JSONObject().put("path", item.cloudId ?: item.path).toString()
                    Request.Builder()
                        .url("https://content.dropboxapi.com/2/files/download")
                        .addHeader("Authorization", "Bearer $token")
                        .addHeader("Dropbox-API-Arg", arg)
                        .post("".toRequestBody(null))
                        .build()
                }
                CloudProvider.GOOGLE_PHOTOS -> {
                    val url = item.contentUri ?: error("Missing Google Photos media URL.")
                    Request.Builder().url("$url=d").get().build()
                }
                CloudProvider.NEXTCLOUD -> {
                    val baseUrl = config.serverUrl.trimEnd('/')
                    val path = (item.cloudId ?: "/${item.name}").trimStart('/')
                    Request.Builder()
                        .url("$baseUrl/$path")
                        .addHeader("Authorization", Credentials.basic(config.username, config.accessTokenOrPassword))
                        .get()
                        .build()
                }
                CloudProvider.GOOGLE_DRIVE -> error("Use GoogleDriveRepository for Google Drive.")
            }

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("${provider.displayName} download HTTP ${res.code}")
                val ins = res.body?.byteStream() ?: error("Empty download response.")
                FileOutputStream(dest).use { ins.copyTo(it, 64 * 1024) }
            }
            dest
        }
    }

    suspend fun uploadUri(
        provider: CloudProvider,
        config: MultiCloudConfig,
        uri: Uri,
        remoteFolder: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "upload_${System.currentTimeMillis()}"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) name = c.getString(idx)
                }
            }
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected file.")
            val token = config.accessTokenOrPassword.trim()

            val req: Request = when (provider) {
                CloudProvider.ONEDRIVE -> {
                    val folderClean = remoteFolder.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                    val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    Request.Builder()
                        .url("https://graph.microsoft.com/v1.0/me/drive/root:/$folderClean$encoded:/content")
                        .addHeader("Authorization", "Bearer $token")
                        .put(bytes.toRequestBody(mime.toMediaTypeOrNull()))
                        .build()
                }
                CloudProvider.DROPBOX -> {
                    val targetPath = if (remoteFolder.isBlank() || remoteFolder == "/") "/$name"
                    else "${remoteFolder.trimEnd('/')}/$name"
                    val arg = JSONObject()
                        .put("path", targetPath)
                        .put("mode", "add")
                        .put("autorename", true)
                        .toString()
                    Request.Builder()
                        .url("https://content.dropboxapi.com/2/files/upload")
                        .addHeader("Authorization", "Bearer $token")
                        .addHeader("Dropbox-API-Arg", arg)
                        .post(bytes.toRequestBody("application/octet-stream".toMediaType()))
                        .build()
                }
                CloudProvider.NEXTCLOUD -> {
                    val base = config.serverUrl.trimEnd('/')
                    val folderClean = remoteFolder.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                    val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    Request.Builder()
                        .url("$base/$folderClean$encoded")
                        .addHeader("Authorization", Credentials.basic(config.username, config.accessTokenOrPassword))
                        .put(bytes.toRequestBody(mime.toMediaTypeOrNull()))
                        .build()
                }
                CloudProvider.GOOGLE_PHOTOS -> error("Google Photos Library API supports browsing & downloading in read-only mode.")
                CloudProvider.GOOGLE_DRIVE -> error("Use GoogleDriveRepository for Google Drive.")
            }

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("${provider.displayName} upload HTTP ${res.code}: ${res.body?.string()?.take(180)}")
                "Uploaded \"$name\" to ${provider.displayName}"
            }
        }
    }

    private fun listOneDrive(token: String, folderId: String): Result<List<FileItem>> = runCatching {
        if (token.isBlank()) error("Enter a Microsoft Graph access token to browse OneDrive.")
        val url = if (folderId.isBlank() || folderId == "root") {
            "https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=100"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/$folderId/children?\$top=100"
        }
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) error("OneDrive HTTP ${res.code}: ${parseError(body)}")
            val arr = JSONObject(body).optJSONArray("value") ?: return@use emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name", "Untitled")
                    val isFolder = obj.has("folder")
                    val mime = if (isFolder) "inode/directory"
                    else obj.optJSONObject("file")?.optString("mimeType") ?: "application/octet-stream"
                    add(
                        FileItem(
                            id = "od_$id",
                            name = name,
                            path = "onedrive://$id/$name",
                            size = obj.optLong("size", 0L),
                            lastModified = parseIso(obj.optString("lastModifiedDateTime")),
                            mimeType = mime,
                            isDirectory = isFolder,
                            isCloud = true,
                            cloudId = id,
                            category = categoryForMime(mime, name)
                        )
                    )
                }
            }
        }
    }

    private fun listDropbox(token: String, path: String): Result<List<FileItem>> = runCatching {
        if (token.isBlank()) error("Enter a Dropbox access token to browse Dropbox.")
        val normalized = if (path == "/" || path == "root") "" else path
        val payload = JSONObject().put("path", normalized).put("limit", 100).toString()
        val req = Request.Builder()
            .url("https://api.dropboxapi.com/2/files/list_folder")
            .addHeader("Authorization", "Bearer $token")
            .post(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) error("Dropbox HTTP ${res.code}: ${parseError(body)}")
            val arr = JSONObject(body).optJSONArray("entries") ?: return@use emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tag = obj.optString(".tag")
                    val isFolder = tag == "folder"
                    val name = obj.optString("name", "Untitled")
                    val pathLower = obj.optString("path_display", "/$name")
                    val mime = if (isFolder) "inode/directory" else guessMime(name)
                    add(
                        FileItem(
                            id = "dbx_${obj.optString("id", pathLower)}",
                            name = name,
                            path = "dropbox://$pathLower",
                            size = obj.optLong("size", 0L),
                            lastModified = parseIso(obj.optString("server_modified")),
                            mimeType = mime,
                            isDirectory = isFolder,
                            isCloud = true,
                            cloudId = pathLower,
                            category = categoryForMime(mime, name)
                        )
                    )
                }
            }
        }
    }

    private fun listGooglePhotos(token: String): Result<List<FileItem>> = runCatching {
        if (token.isBlank()) error("Connect with a Google Photos OAuth token to browse photos.")
        val req = Request.Builder()
            .url("https://photoslibrary.googleapis.com/v1/mediaItems?pageSize=60")
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) error("Google Photos HTTP ${res.code}: ${parseError(body)}")
            val arr = JSONObject(body).optJSONArray("mediaItems") ?: return@use emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("filename", "photo_$id.jpg")
                    val mime = obj.optString("mimeType", "image/jpeg")
                    val baseUrl = obj.optString("baseUrl")
                    val creation = obj.optJSONObject("mediaMetadata")?.optString("creationTime")
                    add(
                        FileItem(
                            id = "gphoto_$id",
                            name = name,
                            path = "gphotos://$id/$name",
                            size = 0L,
                            lastModified = parseIso(creation),
                            mimeType = mime,
                            isDirectory = false,
                            isCloud = true,
                            cloudId = id,
                            category = if (mime.startsWith("video/")) FileCategory.VIDEOS else FileCategory.IMAGES,
                            thumbnailUri = "$baseUrl=w320-h320-c",
                            contentUri = baseUrl
                        )
                    )
                }
            }
        }
    }

    private fun listWebDav(config: MultiCloudConfig, relPath: String): Result<List<FileItem>> = runCatching {
        val base = config.serverUrl.trimEnd('/')
        if (base.isBlank()) error("Enter a Nextcloud / WebDAV server URL.")
        val path = relPath.trim('/')
        val url = if (path.isEmpty()) "$base/" else "$base/$path/"
        val propfindBody = """
            <?xml version="1.0" encoding="utf-8" ?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:resourcetype/>
                <d:getcontentlength/>
                <d:getlastmodified/>
                <d:getcontenttype/>
              </d:prop>
            </d:propfind>
        """.trimIndent()
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", Credentials.basic(config.username, config.accessTokenOrPassword))
            .addHeader("Depth", "1")
            .method("PROPFIND", propfindBody.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { res ->
            val xml = res.body?.string().orEmpty()
            if (res.code !in 200..299 && res.code != 207) {
                error("WebDAV HTTP ${res.code}")
            }
            parseWebDavXml(xml, url)
        }
    }

    private fun parseWebDavXml(xml: String, requestedUrl: String): List<FileItem> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val responses = doc.getElementsByTagNameNS("*", "response")
        val reqPath = Uri.parse(requestedUrl).path?.trimEnd('/') ?: ""
        val items = mutableListOf<FileItem>()
        for (i in 0 until responses.length) {
            val node = responses.item(i) as? org.w3c.dom.Element ?: continue
            val href = node.getElementsByTagNameNS("*", "href").item(0)?.textContent?.trim() ?: continue
            val decodedHref = Uri.decode(href)
            if (decodedHref.trimEnd('/') == reqPath) continue
            val name = decodedHref.trimEnd('/').substringAfterLast('/')
            if (name.isBlank()) continue
            val isDir = node.getElementsByTagNameNS("*", "collection").length > 0
            val size = node.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent?.toLongOrNull() ?: 0L
            val mimeRaw = node.getElementsByTagNameNS("*", "getcontenttype").item(0)?.textContent?.trim()
            val mime = if (isDir) "inode/directory" else mimeRaw?.takeIf { it.isNotBlank() } ?: guessMime(name)
            items.add(
                FileItem(
                    id = "dav_$decodedHref",
                    name = name,
                    path = "webdav://$decodedHref",
                    size = size,
                    lastModified = 0L,
                    mimeType = mime,
                    isDirectory = isDir,
                    isCloud = true,
                    cloudId = decodedHref,
                    category = categoryForMime(mime, name)
                )
            )
        }
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun parseError(body: String): String = runCatching {
        val obj = JSONObject(body)
        obj.optJSONObject("error")?.optString("message")
            ?: obj.optString("error_summary").takeIf { it.isNotBlank() }
            ?: body.take(160)
    }.getOrDefault(body.take(160))

    private fun parseIso(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'").firstNotNullOfOrNull { pat ->
            runCatching {
                SimpleDateFormat(pat, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)?.time
            }.getOrNull()
        } ?: 0L
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun categoryForMime(mime: String, name: String): FileCategory {
        val m = mime.lowercase(Locale.US)
        return when {
            m.startsWith("image/") -> FileCategory.IMAGES
            m.startsWith("video/") -> FileCategory.VIDEOS
            m.startsWith("audio/") -> FileCategory.AUDIO
            m.contains("pdf") || m.startsWith("text/") || name.endsWith(".md", true) -> FileCategory.DOCUMENTS
            m.contains("zip") || m.contains("7z") || m.contains("tar") -> FileCategory.ARCHIVES
            else -> FileCategory.CLOUD
        }
    }
}
