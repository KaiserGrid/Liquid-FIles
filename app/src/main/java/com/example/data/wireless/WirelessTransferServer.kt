package com.example.data.wireless

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.FileItem
import com.example.data.model.TransferDirection
import com.example.data.model.TransferLogEntry
import com.example.data.model.TransferProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Lightweight embedded HTTP/HTTPS server enabling direct wireless file transfers between
 * this Android device and any computer or mobile phone on the same Wi-Fi/LAN.
 */
class WirelessTransferServer(
    private val context: Context,
    private val onTransferEvent: (TransferLogEntry) -> Unit,
    private val onFileReceived: (File) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private var activeProtocol: TransferProtocol = TransferProtocol.HTTP
    private var activePort: Int = TransferProtocol.HTTP.defaultPort
    private var activePin: String = ""
    private var requirePin: Boolean = true

    init {
        activeInstance = this
    }

    val isServerRunning: Boolean
        get() = running.get()

    @Volatile
    private var sharedItemsProvider: () -> List<FileItem> = { emptyList() }

    @Volatile
    private var saveTreeUriProvider: () -> String? = { null }

    val receivedDir: File
        get() {
            val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val candidate = File(publicDownloads, "LiquidFiles")
            return if (publicDownloads != null && publicDownloads.exists() && (candidate.exists() || candidate.mkdirs()) && candidate.canWrite()) {
                candidate
            } else {
                File(context.filesDir, "received").apply { mkdirs() }
            }
        }

    fun setSharedItemsProvider(provider: () -> List<FileItem>) {
        sharedItemsProvider = provider
    }

    fun setSaveTreeUriProvider(provider: () -> String?) {
        saveTreeUriProvider = provider
    }

    fun getLocalIpAddress(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching "127.0.0.1"
            var fallback: String? = null
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (nif.name.startsWith("wlan") || nif.name.startsWith("ap") || nif.name.startsWith("eth")) {
                            return@runCatching ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    fun generatePin(): String {
        val code = SecureRandom().nextInt(900000) + 100000
        return code.toString()
    }

    suspend fun start(
        protocol: TransferProtocol,
        preferredPort: Int,
        requirePin: Boolean,
        pin: String
    ): Result<Pair<TransferProtocol, Int>> = withContext(Dispatchers.IO) {
        stop()
        runCatching {
            this@WirelessTransferServer.requirePin = requirePin
            this@WirelessTransferServer.activePin = pin

            val ip = getLocalIpAddress()
            val socket = bindAvailableSocket(protocol, preferredPort, ip)
            serverSocket = socket
            activeProtocol = protocol
            activePort = socket.localPort
            running.set(true)

            val pool = Executors.newCachedThreadPool()
            executor = pool

            pool.execute {
                while (running.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        client.soTimeout = 30_000
                        pool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (!running.get()) break
                    }
                }
            }
            activeProtocol to activePort
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor?.shutdownNow()
        executor = null
    }

    private fun bindAvailableSocket(protocol: TransferProtocol, preferredPort: Int, ip: String): ServerSocket {
        val sslFactory = if (protocol == TransferProtocol.HTTPS) {
            SelfSignedCertFactory.createServerSslContext(ip).serverSocketFactory
        } else {
            null
        }
        var port = preferredPort.coerceIn(1024, 65535)
        repeat(10) {
            try {
                return if (sslFactory != null) {
                    sslFactory.createServerSocket(port, 32)
                } else {
                    ServerSocket(port, 32)
                }
            } catch (_: Exception) {
                port = if (port >= 65530) 8080 else port + 1
            }
        }
        return if (sslFactory != null) {
            sslFactory.createServerSocket(0, 32)
        } else {
            ServerSocket(0, 32)
        }
    }

    private fun handleClient(socket: Socket) {
        val peerIp = socket.inetAddress?.hostAddress ?: "unknown"
        socket.use { client ->
            try {
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    writeSimpleResponse(output, 400, "Bad Request", "Invalid HTTP request line")
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val rawTarget = parts[1]

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase(Locale.US)] =
                            line.substring(idx + 1).trim()
                    }
                }

                val pathOnly = rawTarget.substringBefore('?')
                val queryParams = parseQueryParams(rawTarget.substringAfter('?', ""))
                val providedPin = queryParams["pin"] ?: headers["x-transfer-pin"].orEmpty()

                val isAuthorized = !requirePin || providedPin == activePin
                if (!isAuthorized) {
                    if (pathOnly == "/" || pathOnly.isEmpty()) {
                        writeHtmlResponse(output, 401, buildPinGateHtml())
                    } else {
                        writeSimpleResponse(output, 401, "Unauthorized", "Valid 6-digit transfer PIN required")
                    }
                    return
                }

                when {
                    method == "GET" && (pathOnly == "/" || pathOnly == "/index.html") -> {
                        val pinParam = if (requirePin) activePin else ""
                        writeHtmlResponse(output, 200, buildPortalHtml(pinParam))
                    }
                    method == "GET" && pathOnly == "/api/files" -> {
                        val json = buildFilesJson()
                        writeBytesResponse(output, 200, "OK", "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && pathOnly == "/download" -> {
                        val id = queryParams["id"] ?: ""
                        handleDownload(id, peerIp, output)
                    }
                    (method == "POST" || method == "PUT") && pathOnly == "/upload" -> {
                        handleUpload(input, headers, queryParams, peerIp, output)
                    }
                    method == "OPTIONS" -> {
                        writeCorsResponse(output)
                    }
                    else -> {
                        writeSimpleResponse(output, 404, "Not Found", "Endpoint not found")
                    }
                }
            } catch (_: Exception) {
                // Gracefully swallow broken client connections
            }
        }
    }

    private fun handleDownload(encodedId: String, peerIp: String, output: BufferedOutputStream) {
        val target = sharedItemsProvider().find { it.id == encodedId && !it.isDirectory }
        if (target == null) {
            writeSimpleResponse(output, 404, "Not Found", "Shared file not found")
            return
        }

        val safeName = sanitizeFilename(target.name)
        val mime = target.mimeType.ifBlank { "application/octet-stream" }
        val diskFile = if (!target.isCloud && target.contentUri == null && !target.path.startsWith("content://")) {
            File(target.path)
        } else null
        val contentUri = target.contentUri?.let { Uri.parse(it) }
            ?: target.path.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }

        if (diskFile != null && diskFile.exists() && diskFile.canRead()) {
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: $mime\r\n")
                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                append("Content-Length: ${diskFile.length()}\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(Charsets.UTF_8))
            FileInputStream(diskFile).use { fis ->
                val buf = ByteArray(16_384)
                var read = fis.read(buf)
                while (read != -1) {
                    output.write(buf, 0, read)
                    read = fis.read(buf)
                }
            }
            output.flush()
            onTransferEvent(
                TransferLogEntry(
                    id = UUID.randomUUID().toString(),
                    fileName = target.name,
                    sizeBytes = diskFile.length(),
                    direction = TransferDirection.SENT,
                    peerAddress = peerIp,
                    timestamp = System.currentTimeMillis(),
                    protocol = activeProtocol.name
                )
            )
        } else if (contentUri != null) {
            val stream = runCatching { context.contentResolver.openInputStream(contentUri) }.getOrNull()
            if (stream == null) {
                writeSimpleResponse(output, 404, "Not Found", "Unable to read selected file from storage")
                return
            }
            val bytesStreamed = stream.use { ins ->
                val tmp = File.createTempFile("dl_", ".tmp", context.cacheDir)
                try {
                    FileOutputStream(tmp).use { fos -> ins.copyTo(fos) }
                    val header = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: $mime\r\n")
                        append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                        append("Content-Length: ${tmp.length()}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(header.toByteArray(Charsets.UTF_8))
                    FileInputStream(tmp).use { fis -> fis.copyTo(output) }
                    output.flush()
                    tmp.length()
                } finally {
                    tmp.delete()
                }
            }
            onTransferEvent(
                TransferLogEntry(
                    id = UUID.randomUUID().toString(),
                    fileName = target.name,
                    sizeBytes = bytesStreamed,
                    direction = TransferDirection.SENT,
                    peerAddress = peerIp,
                    timestamp = System.currentTimeMillis(),
                    protocol = activeProtocol.name
                )
            )
        } else {
            writeSimpleResponse(output, 404, "Not Found", "File bytes are not accessible on device storage")
        }
    }

    private fun handleUpload(
        input: BufferedInputStream,
        headers: Map<String, String>,
        queryParams: Map<String, String>,
        peerIp: String,
        output: BufferedOutputStream
    ) {
        val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
        if (contentLength <= 0L || contentLength > MAX_UPLOAD_BYTES) {
            writeSimpleResponse(output, 413, "Payload Too Large", "File must be between 1 byte and 100 MB")
            return
        }

        val contentType = headers["content-type"].orEmpty()
        val bodyBytes = readFixedBytes(input, contentLength.toInt())

        val (rawFileName, filePayload) = if (contentType.startsWith("multipart/form-data", ignoreCase = true)) {
            val boundary = contentType.substringAfter("boundary=", "").trim().trim('"')
            if (boundary.isBlank()) {
                writeSimpleResponse(output, 400, "Bad Request", "Missing multipart boundary")
                return
            }
            parseMultipartSingleFile(bodyBytes, boundary)
                ?: run {
                    writeSimpleResponse(output, 400, "Bad Request", "No file part found in upload")
                    return
                }
        } else {
            val fallbackName = queryParams["name"] ?: headers["x-file-name"] ?: "received_${System.currentTimeMillis()}.bin"
            fallbackName to bodyBytes
        }

        val safeName = sanitizeFilename(rawFileName)
        var savedName = safeName
        var savedSize = filePayload.size.toLong()
        var savedFile: File? = null

        val treeUriStr = saveTreeUriProvider()
        val savedViaSaf = if (!treeUriStr.isNullOrBlank()) {
            runCatching {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
                if (tree != null && tree.canWrite()) {
                    var targetName = safeName
                    var idx = 1
                    while (tree.findFile(targetName) != null) {
                        val dot = safeName.lastIndexOf('.')
                        val base = if (dot > 0) safeName.substring(0, dot) else safeName
                        val ext = if (dot > 0) safeName.substring(dot) else ""
                        targetName = "${base}_$idx$ext"
                        idx++
                    }
                    val doc = tree.createFile("application/octet-stream", targetName)
                        ?: error("Failed to create file in chosen folder")
                    context.contentResolver.openOutputStream(doc.uri)?.use { it.write(filePayload) }
                        ?: error("Failed to write bytes to chosen folder")
                    savedName = doc.name ?: targetName
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        } else {
            false
        }

        if (!savedViaSaf) {
            val destDir = receivedDir
            var destination = File(destDir, safeName)
            // Strict path traversal guard with trailing separator
            val basePrefix = destDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
            if (!destination.canonicalPath.startsWith(basePrefix)) {
                writeSimpleResponse(output, 400, "Bad Request", "Invalid filename")
                return
            }
            var counter = 1
            while (destination.exists()) {
                val dot = safeName.lastIndexOf('.')
                val base = if (dot > 0) safeName.substring(0, dot) else safeName
                val ext = if (dot > 0) safeName.substring(dot) else ""
                destination = File(destDir, "${base}_$counter$ext")
                counter++
            }
            FileOutputStream(destination).use { fos -> fos.write(filePayload) }
            savedName = destination.name
            savedSize = destination.length()
            savedFile = destination
        }

        savedFile?.let { onFileReceived(it) }
        onTransferEvent(
            TransferLogEntry(
                id = UUID.randomUUID().toString(),
                fileName = savedName,
                sizeBytes = savedSize,
                direction = TransferDirection.RECEIVED,
                peerAddress = peerIp,
                timestamp = System.currentTimeMillis(),
                protocol = activeProtocol.name
            )
        )

        val json = """{"status":"ok","fileName":"${escapeJson(savedName)}","size":$savedSize}"""
        writeBytesResponse(output, 200, "OK", "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun parseMultipartSingleFile(body: ByteArray, boundary: String): Pair<String, ByteArray>? {
        val boundaryBytes = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val headerEndMarker = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        val startIdx = indexOfBytes(body, boundaryBytes, 0)
        if (startIdx < 0) return null

        var searchFrom = startIdx + boundaryBytes.size
        while (searchFrom < body.size) {
            val headerStart = if (searchFrom + 2 <= body.size && body[searchFrom] == '\r'.code.toByte() && body[searchFrom + 1] == '\n'.code.toByte()) {
                searchFrom + 2
            } else {
                searchFrom
            }
            val headerEnd = indexOfBytes(body, headerEndMarker, headerStart)
            if (headerEnd < 0) break

            val headerText = String(body, headerStart, headerEnd - headerStart, Charsets.UTF_8)
            val dataStart = headerEnd + headerEndMarker.size
            val nextBoundary = indexOfBytes(body, boundaryBytes, dataStart)
            if (nextBoundary < 0) break

            // Trim trailing CRLF right before next boundary
            val dataEnd = if (nextBoundary >= 2 && body[nextBoundary - 2] == '\r'.code.toByte() && body[nextBoundary - 1] == '\n'.code.toByte()) {
                nextBoundary - 2
            } else {
                nextBoundary
            }

            if (headerText.contains("filename=", ignoreCase = true)) {
                val fileName = headerText.substringAfter("filename=\"", "")
                    .substringBefore("\"")
                    .ifBlank { "upload_${System.currentTimeMillis()}" }
                return fileName to body.copyOfRange(dataStart, dataEnd)
            }
            searchFrom = nextBoundary + boundaryBytes.size
        }
        return null
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
        outer@ for (i in fromIndex..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readFixedBytes(input: InputStream, count: Int): ByteArray {
        val result = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(result, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) result else result.copyOf(offset)
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (buf.size() == 0) null else buf.toString(Charsets.ISO_8859_1.name())
            }
            if (b == '\n'.code) {
                val arr = buf.toByteArray()
                val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                return String(arr, 0, len, Charsets.ISO_8859_1)
            }
            buf.write(b)
            prev = b
            if (buf.size() > 8192) break
        }
        return buf.toString(Charsets.ISO_8859_1.name())
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null else {
                val key = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val value = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                key to value
            }
        }.toMap()
    }

    private fun buildFilesJson(): String {
        val items = sharedItemsProvider().filterNot { it.isDirectory }
        return items.joinToString(prefix = "[", postfix = "]") { item ->
            """{"id":"${escapeJson(item.id)}","name":"${escapeJson(item.name)}","size":${item.size},"mimeType":"${escapeJson(item.mimeType)}"}"""
        }
    }

    private fun buildPinGateHtml(): String {
        return """
            <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>Liquid Files — Unlock</title>
            <style>
              body{margin:0;min-height:100vh;display:grid;place-items:center;font-family:system-ui,sans-serif;background:#0a0c10;color:#f1f5f9;}
              .card{background:rgba(29,34,45,.82);border:1px solid rgba(255,255,255,.14);border-radius:24px;padding:32px;max-width:340px;width:90%;text-align:center;backdrop-filter:blur(16px);}
              input{width:100%;padding:14px;border-radius:14px;border:1px solid rgba(0,229,255,.4);background:#0f172a;color:#fff;font-size:20px;letter-spacing:6px;text-align:center;box-sizing:border-box;margin:16px 0;}
              button{width:100%;padding:14px;border:none;border-radius:14px;background:linear-gradient(90deg,#00e5ff,#b388ff);color:#0a0c10;font-weight:700;font-size:15px;cursor:pointer;}
            </style></head><body>
            <form class="card" method="GET" action="/">
              <h2>Liquid Files</h2>
              <p style="opacity:.7;font-size:14px;">Enter the 6-digit PIN shown on the phone.</p>
              <input name="pin" maxlength="6" inputmode="numeric" placeholder="000000" required/>
              <button type="submit">Connect</button>
            </form></body></html>
        """.trimIndent()
    }

    private fun buildPortalHtml(pin: String): String {
        val items = sharedItemsProvider().filterNot { it.isDirectory }
        val encodedPin = if (pin.isNotBlank()) "&pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
        val uploadUrl = if (pin.isNotBlank()) "/upload?pin=${URLEncoder.encode(pin, "UTF-8")}" else "/upload"
        val fileRows = if (items.isEmpty()) {
            """<div style="opacity:.6;padding:24px;text-align:center;">No files currently shared. Upload a file below to send it to the device!</div>"""
        } else {
            items.joinToString("") { item ->
                val safeName = escapeHtml(item.name)
                val sizeLabel = formatBytes(item.size)
                val encodedId = URLEncoder.encode(item.id, "UTF-8")
                """<div class="row"><div><div class="name">$safeName</div><div class="meta">$sizeLabel</div></div><a class="dl" href="/download?id=$encodedId$encodedPin">Download</a></div>"""
            }
        }

        return """
            <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>Liquid Files Wireless Hub</title>
            <style>
              body{margin:0;min-height:100vh;font-family:system-ui,-apple-system,sans-serif;background:radial-gradient(circle at top right,#1d2642,#0a0c10 55%);color:#f1f5f9;padding:24px;}
              .wrap{max-width:680px;margin:0 auto;display:grid;gap:20px;}
              .card{background:rgba(29,34,45,.72);border:1px solid rgba(255,255,255,.12);border-radius:24px;padding:22px;backdrop-filter:blur(18px);}
              h1{margin:0;font-size:24px;} .sub{opacity:.65;font-size:13px;margin-top:4px;}
              .row{display:flex;justify-content:space-between;align-items:center;padding:12px 0;border-bottom:1px solid rgba(255,255,255,.07);gap:12px;}
              .row:last-child{border-bottom:none;} .name{font-weight:600;word-break:break-all;} .meta{opacity:.6;font-size:12px;}
              .dl{text-decoration:none;background:rgba(0,229,255,.18);color:#00e5ff;padding:8px 14px;border-radius:12px;font-weight:600;font-size:13px;white-space:nowrap;}
              .drop{display:grid;gap:12px;} input[type=file]{color:#cbd5e1;}
              button{padding:12px 18px;border:none;border-radius:14px;background:linear-gradient(90deg,#00e5ff,#b388ff);color:#0a0c10;font-weight:700;cursor:pointer;}
              #status{font-size:13px;color:#00e5ff;}
            </style></head><body>
            <div class="wrap">
              <div class="card"><h1>Liquid Files Wireless Hub</h1><div class="sub">Direct ${activeProtocol.name} transfer · Connected to Android device</div></div>
              <div class="card">
                <h3 style="margin-top:0;">Send file to phone</h3>
                <form id="uploadForm" class="drop">
                  <input id="fileInput" type="file" name="file" required/>
                  <button type="submit">Upload to Liquid Files</button>
                  <div id="status"></div>
                </form>
              </div>
              <div class="card"><h3 style="margin-top:0;">Download from phone (${items.size})</h3>$fileRows</div>
            </div>
            <script>
              document.getElementById('uploadForm').addEventListener('submit', async (e) => {
                e.preventDefault();
                const file = document.getElementById('fileInput').files[0];
                if (!file) return;
                const status = document.getElementById('status');
                status.textContent = 'Uploading ' + file.name + '...';
                const fd = new FormData(); fd.append('file', file);
                try {
                  const r = await fetch('$uploadUrl', { method: 'POST', body: fd });
                  const j = await r.json();
                  status.textContent = r.ok ? 'Sent: ' + j.fileName : 'Failed: ' + r.status;
                  if (r.ok) setTimeout(() => location.reload(), 800);
                } catch (err) { status.textContent = 'Upload error: ' + err; }
              });
            </script></body></html>
        """.trimIndent()
    }

    private fun writeCorsResponse(output: BufferedOutputStream) {
        val res = "HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, POST, PUT, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, X-Transfer-Pin, X-File-Name\r\nConnection: close\r\n\r\n"
        output.write(res.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun writeHtmlResponse(output: BufferedOutputStream, status: Int, html: String) {
        val reason = if (status == 200) "OK" else "Unauthorized"
        writeBytesResponse(output, status, reason, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun writeSimpleResponse(output: BufferedOutputStream, status: Int, reason: String, message: String) {
        writeBytesResponse(output, status, reason, "text/plain; charset=utf-8", message.toByteArray(Charsets.UTF_8))
    }

    private fun writeBytesResponse(
        output: BufferedOutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    suspend fun sendFileToPeer(
        peerUrlRaw: String,
        fileItem: FileItem,
        pin: String,
        trustSelfSignedHttps: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = peerUrlRaw.trim().trimEnd('/')
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "URL must start with http:// or https://"
            }

            val uploadUrl = if (base.contains("/upload")) base else "$base/upload"
            val finalUrl = if (pin.isNotBlank() && !uploadUrl.contains("pin=")) {
                val sep = if (uploadUrl.contains("?")) "&" else "?"
                "$uploadUrl${sep}pin=${URLEncoder.encode(pin.trim(), "UTF-8")}"
            } else {
                uploadUrl
            }

            val client = buildPeerHttpClient(trustSelfSignedHttps)
            val diskFile = if (!fileItem.isCloud && fileItem.contentUri == null && !fileItem.path.startsWith("content://")) {
                File(fileItem.path)
            } else null
            val contentUri = fileItem.contentUri?.let { Uri.parse(it) }
                ?: fileItem.path.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
            val mediaType = fileItem.mimeType.ifBlank { "application/octet-stream" }.toMediaTypeOrNull()

            val filePart = when {
                diskFile != null && diskFile.exists() && diskFile.canRead() ->
                    MultipartBody.Part.createFormData("file", sanitizeFilename(fileItem.name), diskFile.asRequestBody(mediaType))
                contentUri != null -> {
                    val bytes = context.contentResolver.openInputStream(contentUri)?.use { it.readBytes() }
                        ?: error("Could not read selected file bytes")
                    MultipartBody.Part.createFormData(
                        "file",
                        sanitizeFilename(fileItem.name),
                        bytes.toRequestBody(mediaType)
                    )
                }
                else -> error("Selected file is not readable from device storage")
            }

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addPart(filePart)
                .build()

            val reqBuilder = Request.Builder()
                .url(finalUrl)
                .post(body)
            if (pin.isNotBlank()) {
                reqBuilder.addHeader("X-Transfer-Pin", pin.trim())
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Peer returned HTTP ${response.code}")
                }
                val protocolLabel = if (finalUrl.startsWith("https://")) "HTTPS" else "HTTP"
                onTransferEvent(
                    TransferLogEntry(
                        id = UUID.randomUUID().toString(),
                        fileName = fileItem.name,
                        sizeBytes = if (diskFile != null && diskFile.exists()) diskFile.length() else fileItem.size,
                        direction = TransferDirection.SENT,
                        peerAddress = base,
                        timestamp = System.currentTimeMillis(),
                        protocol = protocolLabel
                    )
                )
                "Sent ${fileItem.name} to $base"
            }
        }
    }

    private fun buildPeerHttpClient(trustSelfSignedHttps: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)

        if (trustSelfSignedHttps) {
            // Only enabled when user explicitly opts in for local LAN self-signed HTTPS devices
            val trustAll = arrayOf<TrustManager>(
                object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }
            )
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, trustAll, SecureRandom())
            }
            builder.sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            builder.hostnameVerifier { _, _ -> true }
        }
        return builder.build()
    }

    private fun sanitizeFilename(name: String): String {
        val cleaned = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\r\\n\\t:*?\"<>|]"), "_")
            .trim('.')
            .trim()
        return cleaned.ifBlank { "file_${System.currentTimeMillis()}" }.take(180)
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun escapeJson(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "")

    private fun formatBytes(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt().coerceAtMost(units.lastIndex)
        return String.format(Locale.getDefault(), "%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }

    companion object {
        private const val MAX_UPLOAD_BYTES = 100L * 1024L * 1024L

        @Volatile
        var activeInstance: WirelessTransferServer? = null
    }
}
