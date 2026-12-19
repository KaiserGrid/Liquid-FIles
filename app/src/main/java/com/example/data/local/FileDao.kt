package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @Query("SELECT * FROM starred_files")
    fun getStarredFiles(): Flow<List<StarredFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starFile(file: StarredFileEntity)

    @Query("DELETE FROM starred_files WHERE path = :path")
    suspend fun unstarFile(path: String)

    @Query("SELECT EXISTS(SELECT * FROM starred_files WHERE path = :path)")
    suspend fun isStarred(path: String): Boolean

    @Query("SELECT path FROM starred_files")
    suspend fun getStarredPaths(): List<String>

    suspend fun getStarredPathsSet(): Set<String> = getStarredPaths().toSet()

    @Query("SELECT * FROM recent_searches ORDER BY timestamp DESC LIMIT 10")
    fun getRecentSearches(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearch(search: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE query = :query")
    suspend fun deleteSearch(query: String)

    @Query("SELECT * FROM trash_files ORDER BY deletedAt DESC")
    fun getTrashFiles(): Flow<List<TrashFileEntity>>

    @Query("SELECT * FROM trash_files")
    suspend fun getTrashFilesOnce(): List<TrashFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashFile(file: TrashFileEntity)

    @Query("DELETE FROM trash_files WHERE id = :id")
    suspend fun deleteTrashFile(id: String)

    @Query("DELETE FROM trash_files")
    suspend fun clearTrash()

    // --- Persistent SQLite File Index + FTS4 Full-Text Search ---

    @Query("SELECT * FROM indexed_files")
    fun observeIndexedFiles(): Flow<List<IndexedFileEntity>>

    @Query("SELECT * FROM indexed_files")
    suspend fun getIndexedFilesOnce(): List<IndexedFileEntity>

    @Query("SELECT COUNT(*) FROM indexed_files")
    suspend fun getIndexedCount(): Int

    @Query("SELECT * FROM indexed_files WHERE category = :category")
    suspend fun getIndexedByCategory(category: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE parentPath = :parentPath")
    suspend fun getIndexedByParent(parentPath: String): List<IndexedFileEntity>

    @Query(
        """
        SELECT indexed_files.* FROM indexed_files
        JOIN indexed_files_fts ON indexed_files.rowid = indexed_files_fts.rowid
        WHERE indexed_files_fts MATCH :ftsQuery
        """
    )
    suspend fun searchIndexedFts(ftsQuery: String): List<IndexedFileEntity>

    @Query(
        """
        SELECT indexed_files.* FROM indexed_files
        JOIN indexed_files_fts ON indexed_files.rowid = indexed_files_fts.rowid
        WHERE indexed_files.category = :category AND indexed_files_fts MATCH :ftsQuery
        """
    )
    suspend fun searchIndexedFtsByCategory(ftsQuery: String, category: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE name LIKE '%' || :query || '%' COLLATE NOCASE OR contentSnippet LIKE '%' || :query || '%' COLLATE NOCASE")
    suspend fun searchIndexedByName(query: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE category = :category AND (name LIKE '%' || :query || '%' COLLATE NOCASE OR contentSnippet LIKE '%' || :query || '%' COLLATE NOCASE)")
    suspend fun searchIndexedByNameAndCategory(query: String, category: String): List<IndexedFileEntity>

    @Query("SELECT path FROM indexed_files WHERE path LIKE '/%'")
    suspend fun getIndexedLocalPaths(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIndexedFile(file: IndexedFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIndexedFiles(files: List<IndexedFileEntity>)

    @Query("DELETE FROM indexed_files WHERE path = :path")
    suspend fun deleteIndexedByPath(path: String)

    @Query("DELETE FROM indexed_files WHERE path IN (:paths)")
    suspend fun deleteIndexedByPaths(paths: List<String>)

    @Query("DELETE FROM indexed_files WHERE path = :dirPath OR path LIKE :dirPrefix")
    suspend fun deleteIndexedByPrefix(dirPath: String, dirPrefix: String)

    @Query("DELETE FROM indexed_files")
    suspend fun clearIndexedFiles()

    @Query("SELECT * FROM index_meta WHERE id = 1")
    fun observeIndexMeta(): Flow<IndexMetaEntity?>

    @Query("SELECT * FROM index_meta WHERE id = 1")
    suspend fun getIndexMeta(): IndexMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIndexMeta(meta: IndexMetaEntity)

    @Transaction
    suspend fun replaceAllIndexedFiles(files: List<IndexedFileEntity>, meta: IndexMetaEntity) {
        clearIndexedFiles()
        files.chunked(500).forEach { chunk ->
            upsertIndexedFiles(chunk)
        }
        upsertIndexMeta(meta)
    }

    // --- Mounted SAF Volumes (SD Card / USB OTG) ---

    @Query("SELECT * FROM mounted_volumes ORDER BY addedAt DESC")
    fun observeMountedVolumes(): Flow<List<MountedVolumeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMountedVolume(volume: MountedVolumeEntity)

    @Query("DELETE FROM mounted_volumes WHERE treeUri = :treeUri")
    suspend fun deleteMountedVolume(treeUri: String)

    // --- LAN & Network Shares (SMB / SFTP / FTP / FTPS / WebDAV) ---

    @Query("SELECT * FROM network_shares ORDER BY addedAt DESC")
    fun observeNetworkShares(): Flow<List<NetworkShareEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNetworkShare(share: NetworkShareEntity)

    @Query("DELETE FROM network_shares WHERE id = :id")
    suspend fun deleteNetworkShare(id: String)

    // --- Two-Way Selective Drive Sync Rules ---

    @Query("SELECT * FROM sync_rules ORDER BY localFolderPath ASC")
    fun observeSyncRules(): Flow<List<SyncRuleEntity>>

    @Query("SELECT * FROM sync_rules WHERE enabled = 1")
    suspend fun getEnabledSyncRules(): List<SyncRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncRule(rule: SyncRuleEntity)

    @Query("DELETE FROM sync_rules WHERE id = :id")
    suspend fun deleteSyncRule(id: String)

    // --- Transfer Queue ---

    @Query("SELECT * FROM transfer_queue ORDER BY createdAt DESC LIMIT 100")
    fun observeTransferQueue(): Flow<List<TransferQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(item: TransferQueueEntity)

    @Query("DELETE FROM transfer_queue WHERE id = :id")
    suspend fun deleteTransfer(id: String)

    @Query("DELETE FROM transfer_queue WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearCompletedTransfers()

    // --- Encrypted Vault ---

    @Query("SELECT * FROM vault_items ORDER BY addedAt DESC")
    fun observeVaultItems(): Flow<List<VaultItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultItem(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteVaultItem(id: String)

    // --- Offline Pinned Drive Files ---

    @Query("SELECT * FROM pinned_drive_files ORDER BY pinnedAt DESC")
    fun observePinnedDriveFiles(): Flow<List<PinnedDriveFileEntity>>

    @Query("SELECT * FROM pinned_drive_files")
    suspend fun getPinnedDriveFilesOnce(): List<PinnedDriveFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedDriveFile(item: PinnedDriveFileEntity)

    @Query("DELETE FROM pinned_drive_files WHERE remoteId = :remoteId")
    suspend fun deletePinnedDriveFile(remoteId: String)

    @Query("DELETE FROM pinned_drive_files")
    suspend fun clearPinnedDriveFiles()
}
