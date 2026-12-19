package com.example.data.model

data class ExifEntry(
    val label: String,
    val value: String
)

data class FileProperties(
    val file: FileItem,
    val existsLocally: Boolean,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val isHidden: Boolean,
    val exactBytes: Long,
    val md5Checksum: String,
    val isMetadataHash: Boolean,
    val resolution: String? = null,
    val megapixels: String? = null,
    val durationFormatted: String? = null,
    val bitrateFormatted: String? = null,
    val exifEntries: List<ExifEntry> = emptyList(),
    val childCount: Int? = null
)

data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val trashPath: String?,
    val size: Long,
    val lastModified: Long,
    val deletedAt: Long,
    val mimeType: String,
    val isDirectory: Boolean,
    val isCloud: Boolean,
    val cloudId: String?,
    val category: FileCategory
)

enum class TransferProtocol(val scheme: String, val defaultPort: Int) {
    HTTP("http", 8080),
    HTTPS("https", 8443)
}

enum class TransferDirection {
    SENT, RECEIVED
}

data class TransferLogEntry(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val direction: TransferDirection,
    val peerAddress: String,
    val timestamp: Long,
    val protocol: String
)

data class WirelessServerState(
    val isRunning: Boolean = false,
    val protocol: TransferProtocol = TransferProtocol.HTTP,
    val ipAddress: String = "127.0.0.1",
    val port: Int = 8080,
    val requirePin: Boolean = true,
    val accessPin: String = "",
    val sharedFiles: List<FileItem> = emptyList(),
    val transferLogs: List<TransferLogEntry> = emptyList(),
    val statusMessage: String? = null,
    val lastError: String? = null,
    val isSendingToPeer: Boolean = false
) {
    val serverUrl: String
        get() = if (requirePin && accessPin.isNotBlank()) {
            "${protocol.scheme}://$ipAddress:$port/?pin=$accessPin"
        } else {
            "${protocol.scheme}://$ipAddress:$port"
        }

    val baseUrl: String
        get() = "${protocol.scheme}://$ipAddress:$port"
}
