package com.example.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.LiquidFilesDatabase
import com.example.data.permissions.StoragePermissionHelper
import com.example.data.repository.FileRepository
import java.util.concurrent.TimeUnit

/**
 * Low-power periodic WorkManager job that keeps the internal SQLite file index
 * fresh via incremental MediaStore delta sync even when Liquid Files is closed.
 */
class StorageSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val status = StoragePermissionHelper.getStatus(applicationContext)
            if (status == com.example.data.permissions.StorageAccessStatus.NONE) {
                return Result.success()
            }
            val db = LiquidFilesDatabase.getDatabase(applicationContext)
            val repo = FileRepository(applicationContext, db.fileDao())
            if (repo.shouldRunFullIndex(status)) {
                repo.performFullIndexToDb()
            } else {
                repo.syncMediaStoreDeltaToDb()
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "liquid_files_periodic_storage_sync"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<StorageSyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
