package com.example.data.network

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.data.local.NetworkShareEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import java.io.File
import java.io.FileOutputStream
import java.util.EnumSet
import java.util.Locale
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Real LAN / NAS network share clients for SMB (v2/v3 via smbj), SFTP (JSch),
 * FTP / FTPS (Apache Commons Net), and WebDAV (OkHttp).
 */
class NetworkShareClients(private val context: Context) {

    private val downloadDir: File
        get() = File(context.cacheDir, "network_cache").apply { mkdirs() }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun listDirectory(
        share: NetworkShareEntity,
        password: String,
        remotePath: String
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            when (share.protocol.uppercase(Locale.US)) {
                "SMB" -> listSmb(share, password, remotePath)
                "SFTP" -> listSftp(share, password, remotePath)
                "FTP" -> listFtp(share, password, remotePath, ftps = false)
                "FTPS" -> listFtp(share, password, remotePath, ftps = true)
                "WEBDAV" -> listWebDav(share, password, remotePath)
                else -> error("Unsupported protocol: ${share.protocol}")
            }
        }
    }

    suspend fun downloadFile(
        share: NetworkShareEntity,
        password: String,
        item: FileItem
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = item.name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            val dest = File(downloadDir, "${share.id}_$safeName")
            val remotePath = item.cloudId ?: item.path
            when (share.protocol.uppercase(Locale.US)) {
                "SMB" -> downloadSmb(share, password, remotePath, dest)
                "SFTP" -> downloadSftp(share, password, remotePath, dest)
                "FTP" -> downloadFtp(share, password, remotePath, dest, ftps = false)
                "FTPS" -> downloadFtp(share, password, remotePath, dest, ftps = true)
                "WEBDAV" -> downloadWebDav(share, password, remotePath, dest)
                else -> error("Unsupported protocol")
            }
            dest
        }
    }

    private fun listSmb(share: NetworkShareEntity, password: String, path: String): List<FileItem> {
        SMBClient().use { smb ->
            smb.connect(share.host, if (share.port > 0) share.port else 445).use { conn ->
                val auth = if (share.username.isBlank()) AuthenticationContext.guest()
                else AuthenticationContext(share.username, password.toCharArray(), "")
                conn.authenticate(auth).use { session ->
                    val shareName = share.shareName.ifBlank { error("Specify SMB share name.") }
                    val disk = session.connectShare(shareName) as DiskShare
                    disk.use { d ->
                        val normPath = path.trim('/').replace('/', '\\')
                        return d.list(normPath)
                            .filter { it.fileName != "." && it.fileName != ".." }
                            .map { info ->
                                val isDir = (info.fileAttributes and 0x10L) != 0L
                                val childPath = if (normPath.isEmpty()) info.fileName else "$normPath\\${info.fileName}"
                                val mime = if (isDir) "inode/directory" else guessMime(info.fileName)
                                FileItem(
                                    id = "smb_${share.id}_$childPath",
                                    name = info.fileName,
                                    path = "smb://${share.host}/$shareName/${childPath.replace('\\', '/')}",
                                    size = info.endOfFile,
                                    lastModified = info.lastWriteTime.toEpochMillis(),
                                    mimeType = mime,
                                    isDirectory = isDir,
                                    isCloud = true,
                                    cloudId = childPath,
                                    category = categoryFor(mime)
                                )
                            }
                            .sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
                    }
                }
            }
        }
    }

    private fun downloadSmb(share: NetworkShareEntity, password: String, remotePath: String, dest: File) {
        SMBClient().use { smb ->
            smb.connect(share.host, if (share.port > 0) share.port else 445).use { conn ->
                val auth = if (share.username.isBlank()) AuthenticationContext.guest()
                else AuthenticationContext(share.username, password.toCharArray(), "")
                conn.authenticate(auth).use { session ->
                    val disk = session.connectShare(share.shareName) as DiskShare
                    disk.use { d ->
                        d.openFile(
                            remotePath.replace('/', '\\'),
                            EnumSet.of(AccessMask.GENERIC_READ),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        ).use { rf ->
                            rf.inputStream.use { ins ->
                                FileOutputStream(dest).use { ins.copyTo(it, 64 * 1024) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun listSftp(share: NetworkShareEntity, password: String, path: String): List<FileItem> {
        val jsch = JSch()
        val session = jsch.getSession(share.username, share.host, if (share.port > 0) share.port else 22)
        session.setPassword(password)
        session.setConfig(Properties().apply { put("StrictHostKeyChecking", "no") })
        session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(12_000)
            val target = path.ifBlank { share.basePath.ifBlank { "." } }
            val entries = channel.ls(target)
            return entries.mapNotNull { raw ->
                val entry = raw as? ChannelSftp.LsEntry ?: return@mapNotNull null
                if (entry.filename == "." || entry.filename == "..") return@mapNotNull null
                val isDir = entry.attrs.isDir
                val full = "${target.trimEnd('/')}/${entry.filename}"
                val mime = if (isDir) "inode/directory" else guessMime(entry.filename)
                FileItem(
                    id = "sftp_${share.id}_$full",
                    name = entry.filename,
                    path = "sftp://${share.host}$full",
                    size = entry.attrs.size,
                    lastModified = entry.attrs.mTime * 1000L,
                    mimeType = mime,
                    isDirectory = isDir,
                    isCloud = true,
                    cloudId = full,
                    category = categoryFor(mime)
                )
            }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun downloadSftp(share: NetworkShareEntity, password: String, remotePath: String, dest: File) {
        val jsch = JSch()
        val session = jsch.getSession(share.username, share.host, if (share.port > 0) share.port else 22)
        session.setPassword(password)
        session.setConfig(Properties().apply { put("StrictHostKeyChecking", "no") })
        session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(12_000)
            FileOutputStream(dest).use { fos ->
                channel.get(remotePath, fos)
            }
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listFtp(share: NetworkShareEntity, password: String, path: String, ftps: Boolean): List<FileItem> {
        val client = if (ftps) FTPSClient() else FTPClient()
        client.connectTimeout = 12_000
        try {
            val port = if (share.port > 0) share.port else 21
            client.connect(share.host, port)
            val user = share.username.ifBlank { "anonymous" }
            if (!client.login(user, password)) error("FTP login failed.")
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            val dir = path.ifBlank { share.basePath.ifBlank { "/" } }
            return client.listFiles(dir).orEmpty()
                .filter { it.name != "." && it.name != ".." }
                .map { f ->
                    val full = "${dir.trimEnd('/')}/${f.name}"
                    val mime = if (f.isDirectory) "inode/directory" else guessMime(f.name)
                    FileItem(
                        id = "ftp_${share.id}_$full",
                        name = f.name,
                        path = "${if (ftps) "ftps" else "ftp"}://${share.host}$full",
                        size = f.size,
                        lastModified = f.timestamp?.timeInMillis ?: 0L,
                        mimeType = mime,
                        isDirectory = f.isDirectory,
                        isCloud = true,
                        cloudId = full,
                        category = categoryFor(mime)
                    )
                }
                .sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        } finally {
            runCatching { if (client.isConnected) client.disconnect() }
        }
    }

    private fun downloadFtp(share: NetworkShareEntity, password: String, remotePath: String, dest: File, ftps: Boolean) {
        val client = if (ftps) FTPSClient() else FTPClient()
        client.connectTimeout = 12_000
        try {
            client.connect(share.host, if (share.port > 0) share.port else 21)
            if (!client.login(share.username.ifBlank { "anonymous" }, password)) error("FTP login failed.")
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            FileOutputStream(dest).use { fos ->
                if (!client.retrieveFile(remotePath, fos)) error("FTP download failed.")
            }
        } finally {
            runCatching { if (client.isConnected) client.disconnect() }
        }
    }

    private fun listWebDav(share: NetworkShareEntity, password: String, path: String): List<FileItem> {
        val scheme = if (share.useHttps) "https" else "http"
        val portPart = if (share.port > 0) ":${share.port}" else ""
        val cleanPath = path.ifBlank { share.basePath }.trim('/')
        val url = if (cleanPath.isEmpty()) "$scheme://${share.host}$portPart/"
        else "$scheme://${share.host}$portPart/$cleanPath/"
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", Credentials.basic(share.username, password))
            .addHeader("Depth", "1")
            .method(
                "PROPFIND",
                """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""
                    .toRequestBody("application/xml".toMediaType())
            )
            .build()
        http.newCall(req).execute().use { res ->
            if (res.code !in 200..299 && res.code != 207) error("WebDAV HTTP ${res.code}")
            val xml = res.body?.string().orEmpty()
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
            val responses = doc.getElementsByTagNameNS("*", "response")
            val reqPath = Uri.parse(url).path?.trimEnd('/') ?: ""
            val out = mutableListOf<FileItem>()
            for (i in 0 until responses.length) {
                val el = responses.item(i) as? org.w3c.dom.Element ?: continue
                val href = Uri.decode(el.getElementsByTagNameNS("*", "href").item(0)?.textContent?.trim() ?: continue)
                if (href.trimEnd('/') == reqPath) continue
                val name = href.trimEnd('/').substringAfterLast('/')
                if (name.isBlank()) continue
                val isDir = el.getElementsByTagNameNS("*", "collection").length > 0
                val size = el.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent?.toLongOrNull() ?: 0L
                val mime = if (isDir) "inode/directory" else guessMime(name)
                out.add(
                    FileItem(
                        id = "wd_${share.id}_$href",
                        name = name,
                        path = "$scheme://${share.host}$portPart$href",
                        size = size,
                        lastModified = 0L,
                        mimeType = mime,
                        isDirectory = isDir,
                        isCloud = true,
                        cloudId = href,
                        category = categoryFor(mime)
                    )
                )
            }
            return out.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    private fun downloadWebDav(share: NetworkShareEntity, password: String, remotePath: String, dest: File) {
        val scheme = if (share.useHttps) "https" else "http"
        val portPart = if (share.port > 0) ":${share.port}" else ""
        val url = "$scheme://${share.host}$portPart/${remotePath.trimStart('/')}"
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", Credentials.basic(share.username, password))
            .get()
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("WebDAV download HTTP ${res.code}")
            res.body?.byteStream()?.use { ins ->
                FileOutputStream(dest).use { ins.copyTo(it, 64 * 1024) }
            } ?: error("Empty response.")
        }
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun categoryFor(mime: String): FileCategory = when {
        mime.startsWith("image/") -> FileCategory.IMAGES
        mime.startsWith("video/") -> FileCategory.VIDEOS
        mime.startsWith("audio/") -> FileCategory.AUDIO
        mime.contains("pdf") || mime.startsWith("text/") -> FileCategory.DOCUMENTS
        mime.contains("zip") || mime.contains("tar") || mime.contains("7z") -> FileCategory.ARCHIVES
        else -> FileCategory.CLOUD
    }
}
