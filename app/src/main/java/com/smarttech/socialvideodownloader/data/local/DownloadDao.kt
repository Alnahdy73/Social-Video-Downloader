package com.smarttech.socialvideodownloader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY downloadDate DESC, id DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE downloadStatus = 'COMPLETED' ORDER BY downloadDate DESC, id DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE mediaType = :mediaType AND downloadStatus = 'COMPLETED' ORDER BY downloadDate DESC, id DESC")
    fun observeCompletedByType(mediaType: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE isFavorite = 1 ORDER BY downloadDate DESC, id DESC")
    fun observeFavorites(): Flow<List<DownloadEntity>>

    @Query(
        "SELECT * FROM downloads WHERE " +
            "title LIKE '%' || :query || '%' COLLATE NOCASE " +
            "OR fileName LIKE '%' || :query || '%' COLLATE NOCASE " +
            "OR platformName LIKE '%' || :query || '%' COLLATE NOCASE " +
            "OR fileExtension LIKE '%' || :query || '%' COLLATE NOCASE " +
            "ORDER BY downloadDate DESC, id DESC"
    )
    fun search(query: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE downloadStatus = 'COMPLETED'")
    suspend fun getAllCompletedSnapshot(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE dedupeKey = :dedupeKey AND filePathOrUri = :filePathOrUri LIMIT 1")
    suspend fun findDuplicateCompleted(dedupeKey: String, filePathOrUri: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE dedupeKey = :dedupeKey AND downloadStatus = :status LIMIT 1")
    suspend fun findByDedupeAndStatus(dedupeKey: String, status: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("UPDATE downloads SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean)

    @Query("UPDATE downloads SET fileName = :newFileName, filePathOrUri = :newUri, title = :newTitle WHERE id = :id")
    suspend fun updateFileMetadata(id: Long, newTitle: String, newFileName: String, newUri: String)

    @Query("UPDATE downloads SET isMissing = :isMissing, fileSize = COALESCE(:refreshedSize, fileSize), fileName = COALESCE(:refreshedName, fileName) WHERE id = :id")
    suspend fun updateAvailability(id: Long, isMissing: Boolean, refreshedSize: Long?, refreshedName: String?)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM downloads WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("DELETE FROM downloads WHERE downloadStatus = 'COMPLETED'")
    suspend fun clearCompletedRecordsOnly(): Int

    @Query("SELECT COUNT(*) FROM downloads WHERE downloadStatus = 'COMPLETED' AND isMissing = 0")
    fun observeAvailableFilesCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM downloads WHERE downloadStatus = 'COMPLETED' AND isMissing = 0")
    fun observeTotalStorageBytes(): Flow<Long>

    @Transaction
    suspend fun insertIfNotDuplicate(entity: DownloadEntity): Long {
        val key = entity.dedupeKey
        val uri = entity.filePathOrUri
        if (!key.isNullOrBlank() && !uri.isNullOrBlank()) {
            val existing = findDuplicateCompleted(key, uri)
            if (existing != null) return existing.id
        } else if (!key.isNullOrBlank() && entity.downloadStatus != "COMPLETED") {
            val existing = findByDedupeAndStatus(key, entity.downloadStatus)
            if (existing != null) {
                update(existing.copy(downloadDate = entity.downloadDate))
                return existing.id
            }
        }
        return insert(entity)
    }
}
