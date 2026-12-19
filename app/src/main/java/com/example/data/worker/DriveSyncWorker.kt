package com.example.data.worker

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.cloud.GoogleDriveRepository
import com.example.data.local.LiquidFilesDatabase
import com.example.data.local.SyncRuleEntity
import com.example.data.local.ThemePreferences
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker executing selective two-way folder sync rules between
 * chosen local folders and Google Drive folders with conflict handling.
 */
class DriveSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = LiquidFilesDatabase.getDatabase(applicationContext)
        val dao = db.fileDao()
        val rules = dao.getEnabledSyncRules()
        if (rules.isEmpty()) return Result.success()

        val clientId = ThemePreferences(applicationContext).driveClientId.first()
        val token = GoogleDriveAuthManager.refreshAccessToken(applicationContext, clientId).accessToken
            ?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        val repo = GoogleDriveRepository(applicationContext)

        for (rule in rules) {
            runCatching {
                val summary = executeRule(repo, token, rule)
                dao.upsertSyncRule(
                    rule.copy(lastSyncMs = System.currentTimeMillis(), lastStatus = summary)
                )
            }.onFailure { err ->
                dao.upsertSyncRule(
                    rule.copy(
                        lastSyncMs = System.currentTimeMillis(),
                        lastStatus = "Error: ${err.message?.take(60) ?: "sync failed"}"
                    )
                )
            }
        }
        return Result.success()
    }

    private suspend fun executeRule(
        repo: GoogleDriveRepository,
        accessToken: String,
        rule: SyncRuleEntity
    ): String {
        val localDir = File(rule.localFolderPath).apply { mkdirs() }
        val localFiles = localDir.listFiles()?.filter { it.isFile }.orEmpty().associateBy { it.name }
        val remoteFiles = repo.listFiles(accessToken, rule.driveFolderId)
            .getOrThrow()
            .filter { !it.isDirectory }
            .associateBy { it.name }

        var uploaded = 0
        var downloaded = 0

        if (rule.direction == "TWO_WAY" || rule.direction == "UPLOAD_ONLY") {
            localFiles.forEach { (name, file) ->
                val remote = remoteFiles[name]
                val shouldUpload = when {
                    remote == null -> true
                    rule.conflictPolicy == "KEEP_NEWEST" -> file.lastModified() > remote.lastModified + 5_000L
                    rule.conflictPolicy == "KEEP_BOTH" -> file.length() != remote.size
                    else -> false
                }
                if (shouldUpload) {
                    repo.uploadUri(accessToken, Uri.fromFile(file), rule.driveFolderId)
                        .onSuccess { uploaded++ }
                }
            }
        }

        if (rule.direction == "TWO_WAY" || rule.direction == "DOWNLOAD_ONLY") {
            remoteFiles.forEach { (name, remote) ->
                val local = localFiles[name]
                val shouldDownload = when {
                    local == null -> true
                    rule.conflictPolicy == "KEEP_NEWEST" -> remote.lastModified > local.lastModified() + 5_000L
                    else -> false
                }
                if (shouldDownload) {
                    repo.downloadFile(accessToken, remote).onSuccess { downloadedFile ->
                        val target = File(localDir, name)
                        if (target.canonicalPath != downloadedFile.canonicalPath) {
                            downloadedFile.copyTo(target, overwrite = true)
                            downloadedFile.delete()
                        }
                        downloaded++
                    }
                }
            }
        }
        return "Synced ↑$uploaded ↓$downloaded"
    }

    companion object {
        private const val UNIQUE_NAME = "liquid_files_drive_selective_sync"

        fun schedule(context: Context, wifiOnly: Boolean = true, chargingOnly: Boolean = false) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(chargingOnly)
                .build()
            val req = PeriodicWorkRequestBuilder<DriveSyncWorker>(2, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}
