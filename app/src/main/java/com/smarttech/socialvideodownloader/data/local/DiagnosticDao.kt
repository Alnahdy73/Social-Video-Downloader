package com.smarttech.socialvideodownloader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DiagnosticDao {
    @Insert
    suspend fun insert(entity: DiagnosticEntity): Long

    @Query("SELECT * FROM diagnostic_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = MAX_RETAINED_EVENTS): Flow<List<DiagnosticEntity>>

    @Query("SELECT * FROM diagnostic_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = MAX_RETAINED_EVENTS): List<DiagnosticEntity>

    @Query(
        """
        DELETE FROM diagnostic_events
        WHERE id NOT IN (
            SELECT id FROM diagnostic_events
            ORDER BY timestampMs DESC, id DESC
            LIMIT :maxCount
        )
        """
    )
    suspend fun trimToMax(maxCount: Int = MAX_RETAINED_EVENTS): Int

    @Query("DELETE FROM diagnostic_events")
    suspend fun clearAll(): Int

    @Query("SELECT COUNT(*) FROM diagnostic_events")
    suspend fun count(): Int

    @Transaction
    suspend fun insertAndTrim(entity: DiagnosticEntity, maxCount: Int = MAX_RETAINED_EVENTS) {
        insert(entity)
        trimToMax(maxCount)
    }

    companion object {
        const val MAX_RETAINED_EVENTS = 200
    }
}
