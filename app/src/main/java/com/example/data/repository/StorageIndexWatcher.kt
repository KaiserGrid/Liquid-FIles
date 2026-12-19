package com.example.data.repository

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.example.data.permissions.StoragePermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Watches device storage in the background via MediaStore ContentObserver + directory FileObservers
 * and incrementally syncs created, modified, renamed, and deleted files into the internal SQLite DB.
 */
class StorageIndexWatcher(
    context: Context,
    private val repository: FileRepository,
    private val scope: CoroutineScope,
    private val onDirectoryChanged: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaObserver: ContentObserver? = null
    private val fileObservers = mutableListOf<FileObserver>()
    private val pendingPaths = ConcurrentHashMap.newKeySet<String>()
    private val pendingDirs = ConcurrentHashMap.newKeySet<String>()

    private var mediaDebounceJob: Job? = null
    private var fileFlushJob: Job? = null

    @Volatile
    var isWatching: Boolean = false
        private set

    fun start() {
        if (isWatching) return
        isWatching = true
        registerMediaStoreObserver()
        registerDirectoryObservers()
    }

    fun restartForPermissionChange() {
        stop()
        start()
    }

    fun stop() {
        isWatching = false
        mediaDebounceJob?.cancel()
        fileFlushJob?.cancel()
        mediaDebounceJob = null
        fileFlushJob = null
        pendingPaths.clear()
        pendingDirs.clear()

        mediaObserver?.let { observer ->
            runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
        }
        mediaObserver = null

        synchronized(fileObservers) {
            fileObservers.forEach { observer ->
                runCatching { observer.stopWatching() }
            }
            fileObservers.clear()
        }
    }

    private fun registerMediaStoreObserver() {
        if (!StoragePermissionHelper.hasMediaAccess(appContext) &&
            !StoragePermissionHelper.hasFullStorageAccess(appContext)
        ) return

        val observer = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scheduleMediaStoreDeltaSync()
            }
        }
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"),
                true,
                observer
            )
            mediaObserver = observer
        }
    }

    private fun registerDirectoryObservers() {
        val dirs = linkedSetOf<File>()
        // Always watch app-managed directories
        dirs.add(repository.receivedDir)
        dirs.add(repository.driveSyncDir)
        dirs.add(File(appContext.filesDir, "pdfs").apply { mkdirs() })
        dirs.add(File(appContext.filesDir, "docs").apply { mkdirs() })
        dirs.add(File(appContext.filesDir, "archives").apply { mkdirs() })

        // Watch root & popular user directories when storage access is available
        if (StoragePermissionHelper.hasFullStorageAccess(appContext)) {
            val root = Environment.getExternalStorageDirectory()
            if (root.exists() && root.isDirectory) {
                dirs.add(root)
                val topLevelNames = listOf(
                    Environment.DIRECTORY_DOWNLOADS,
                    Environment.DIRECTORY_DOCUMENTS,
                    Environment.DIRECTORY_DCIM,
                    Environment.DIRECTORY_PICTURES,
                    Environment.DIRECTORY_MUSIC,
                    Environment.DIRECTORY_MOVIES,
                    Environment.DIRECTORY_RINGTONES,
                    Environment.DIRECTORY_PODCASTS
                )
                topLevelNames.forEach { name ->
                    val sub = File(root, name)
                    if (sub.exists() && sub.isDirectory) {
                        dirs.add(sub)
                        // One level deeper (e.g., DCIM/Camera, Pictures/Screenshots, Download/Telegram)
                        sub.listFiles()?.forEach { child ->
                            if (child.isDirectory && !child.name.startsWith(".")) {
                                dirs.add(child)
                            }
                        }
                    }
                }
            }
        }

        val mask = FileObserver.CREATE or
            FileObserver.CLOSE_WRITE or
            FileObserver.MOVED_TO or
            FileObserver.DELETE or
            FileObserver.MOVED_FROM

        synchronized(fileObservers) {
            dirs.take(64).forEach { dir ->
                val observer = buildObserverForDir(dir, mask)
                if (observer != null) {
                    runCatching {
                        observer.startWatching()
                        fileObservers.add(observer)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun buildObserverForDir(dir: File, mask: Int): FileObserver? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : FileObserver(dir, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        handleFileEvent(dir, path)
                    }
                }
            } else {
                object : FileObserver(dir.absolutePath, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        handleFileEvent(dir, path)
                    }
                }
            }
        }.getOrNull()
    }

    private fun handleFileEvent(dir: File, relativeName: String?) {
        if (relativeName.isNullOrBlank() || relativeName.startsWith(".")) return
        val fullPath = File(dir, relativeName).absolutePath
        pendingPaths.add(fullPath)
        pendingDirs.add(dir.absolutePath)
        scheduleFileFlush()
    }

    private fun scheduleMediaStoreDeltaSync() {
        mediaDebounceJob?.cancel()
        mediaDebounceJob = scope.launch(Dispatchers.IO) {
            delay(2_500L)
            repository.syncMediaStoreDeltaToDb()
        }
    }

    private fun scheduleFileFlush() {
        fileFlushJob?.cancel()
        fileFlushJob = scope.launch(Dispatchers.IO) {
            delay(1_000L)
            val batch = pendingPaths.toList()
            pendingPaths.removeAll(batch.toSet())
            val dirs = pendingDirs.toList()
            pendingDirs.removeAll(dirs.toSet())
            if (batch.isNotEmpty()) {
                repository.syncPathsBatchToDb(batch)
            }
            dirs.forEach { onDirectoryChanged(it) }
        }
    }
}
