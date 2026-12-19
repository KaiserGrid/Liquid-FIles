package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        StarredFileEntity::class,
        RecentSearchEntity::class,
        TrashFileEntity::class,
        IndexedFileEntity::class,
        IndexedFileFtsEntity::class,
        IndexMetaEntity::class,
        MountedVolumeEntity::class,
        NetworkShareEntity::class,
        SyncRuleEntity::class,
        TransferQueueEntity::class,
        VaultItemEntity::class,
        PinnedDriveFileEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class LiquidFilesDatabase : RoomDatabase() {
    abstract fun fileDao(): FileDao

    companion object {
        @Volatile
        private var INSTANCE: LiquidFilesDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `indexed_files` (
                        `path` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `parentPath` TEXT NOT NULL,
                        `size` INTEGER NOT NULL,
                        `lastModified` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `isDirectory` INTEGER NOT NULL,
                        `contentUri` TEXT,
                        `thumbnailUri` TEXT,
                        `indexedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`path`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_indexed_files_parentPath` ON `indexed_files` (`parentPath`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_indexed_files_category` ON `indexed_files` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_indexed_files_name` ON `indexed_files` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_indexed_files_lastModified` ON `indexed_files` (`lastModified`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_indexed_files_size` ON `indexed_files` (`size`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `index_meta` (
                        `id` INTEGER NOT NULL,
                        `lastFullScanMs` INTEGER NOT NULL,
                        `lastMediaStoreDeltaSec` INTEGER NOT NULL,
                        `lastWatcherEventMs` INTEGER NOT NULL,
                        `totalIndexedFiles` INTEGER NOT NULL,
                        `storageAccessMode` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `indexed_files` ADD COLUMN `contentSnippet` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS `indexed_files_fts`
                    USING FTS4(`name` TEXT NOT NULL, `path` TEXT NOT NULL, `category` TEXT NOT NULL, `contentSnippet` TEXT NOT NULL, content=`indexed_files`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `indexed_files_fts`(`docid`, `name`, `path`, `category`, `contentSnippet`)
                    SELECT `rowid`, `name`, `path`, `category`, `contentSnippet` FROM `indexed_files`
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `mounted_volumes` (
                        `treeUri` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `volumeType` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`treeUri`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `network_shares` (
                        `id` TEXT NOT NULL,
                        `alias` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `username` TEXT NOT NULL,
                        `basePath` TEXT NOT NULL,
                        `shareName` TEXT NOT NULL,
                        `useHttps` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_rules` (
                        `id` TEXT NOT NULL,
                        `localFolderPath` TEXT NOT NULL,
                        `driveFolderId` TEXT NOT NULL,
                        `driveFolderName` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `conflictPolicy` TEXT NOT NULL,
                        `wifiOnly` INTEGER NOT NULL,
                        `chargingOnly` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `lastSyncMs` INTEGER NOT NULL,
                        `lastStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transfer_queue` (
                        `id` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `localPath` TEXT NOT NULL,
                        `remoteId` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `transferredBytes` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `pinOffline` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_items` (
                        `id` TEXT NOT NULL,
                        `originalName` TEXT NOT NULL,
                        `originalPath` TEXT NOT NULL,
                        `encryptedFilePath` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pinned_drive_files` (
                        `remoteId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `localCachePath` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `pinnedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`remoteId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): LiquidFilesDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    LiquidFilesDatabase::class.java,
                    "liquid_files_db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
