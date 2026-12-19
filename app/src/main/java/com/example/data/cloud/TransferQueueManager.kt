package com.example.data.cloud

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.data.local.FileDao
import com.example.data.local.PinnedDriveFileEntity
import com.example.data.local.TransferQueueEntity
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Manages background cloud transfer queue records, progress notifications,
 * and offline Drive file pinning cache.
 */
class TransferQueueManager(
    private val context: Context,
    private val dao: FileDao,
    private val driveRepository: GoogleDriveRepository
) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val pinnedDir: File
        get() = File(context.filesDir, "drive_offline_pins").apply { mkdirs() }

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_TRANSFERS,
                "Cloud Transfers",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background cloud upload, download, and offline pin progress"
            }
            notificationManager.createNotificationChannel(ch)
        }
    }

    suspend fun downloadAndOptionallyPin(
        accessToken: String,
        item: FileItem,
        pinOffline: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        val transferId = UUID.randomUUID().toString()
        val entry = TransferQueueEntity(
            id = transferId,
            provider = "GOOGLE_DRIVE",
            direction = "DOWNLOAD",
            fileName = item.name,
            localPath = "",
            remoteId = item.cloudId ?: item.id,
            mimeType = item.mimeType,
            totalBytes = item.size,
            status = "RUNNING",
            pinOffline = pinOffline
        )
        dao.upsertTransfer(entry)
        notifyProgress(transferId.hashCode(), if (pinOffline) "Pinning offline" else "Downloading", item.name, false)

        val result = driveRepository.downloadFile(accessToken, item)
        result.fold(
            onSuccess = { downloaded ->
                val finalFile = if (pinOffline) {
                    val pinned = File(pinnedDir, "${item.cloudId ?: item.id}_${downloaded.name}")
                    downloaded.copyTo(pinned, overwrite = true)
                    dao.upsertPinnedDriveFile(
                        PinnedDriveFileEntity(
                            remoteId = item.cloudId ?: item.id,
                            name = item.name,
                            localCachePath = pinned.absolutePath,
                            mimeType = item.mimeType,
                            sizeBytes = pinned.length()
                        )
                    )
                    pinned
                } else downloaded

                dao.upsertTransfer(
                    entry.copy(
                        localPath = finalFile.absolutePath,
                        transferredBytes = finalFile.length(),
                        totalBytes = finalFile.length().coerceAtLeast(entry.totalBytes),
                        status = "COMPLETED"
                    )
                )
                notifyProgress(transferId.hashCode(), "Transfer complete", item.name, true)
                Result.success(finalFile)
            },
            onFailure = { err ->
                dao.upsertTransfer(
                    entry.copy(
                        status = "FAILED",
                        errorMessage = err.message ?: "Download failed"
                    )
                )
                notificationManager.cancel(transferId.hashCode())
                Result.failure(err)
            }
        )
    }

    suspend fun unpinDriveFile(entity: PinnedDriveFileEntity) = withContext(Dispatchers.IO) {
        runCatching { File(entity.localCachePath).delete() }
        dao.deletePinnedDriveFile(entity.remoteId)
    }

    private fun notifyProgress(id: Int, title: String, text: String, done: Boolean) {
        runCatching {
            val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
                .setSmallIcon(
                    if (done) android.R.drawable.stat_sys_download_done
                    else android.R.drawable.stat_sys_download
                )
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(!done)
                .setAutoCancel(done)
                .setProgress(0, 0, !done)
            notificationManager.notify(id, builder.build())
        }
    }

    companion object {
        const val CHANNEL_TRANSFERS = "liquid_files_transfers"
    }
}
