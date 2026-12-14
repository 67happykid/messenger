package com.example.messenger.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.messenger.data.local.entity.SyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOperationDao {

    @Query(
        """
        SELECT * FROM sync_operations
        ORDER BY createdAtMillis DESC, id DESC
        LIMIT 1
        """
    )
    fun observeLatest(): Flow<SyncOperationEntity?>

    @Query(
        """
        SELECT * FROM sync_operations
        WHERE id = :operationId
        """
    )
    suspend fun read(
        operationId: String
    ): SyncOperationEntity?

    @Query(
        """
        SELECT * FROM sync_operations
        WHERE status IN ('ENQUEUED', 'RUNNING', 'WAITING_RETRY')
        """
    )
    suspend fun readUnfinished(): List<SyncOperationEntity>

    @Upsert
    suspend fun save(
        operation: SyncOperationEntity
    )

    @Query(
        """
        UPDATE sync_operations
        SET status = 'RUNNING',
            attemptCount = :attemptCount,
            pagesLoaded = 0,
            chatsLoaded = 0,
            startedAtMillis = COALESCE(startedAtMillis, :nowMillis),
            finishedAtMillis = NULL,
            errorMessage = NULL
        WHERE id = :operationId
          AND status IN ('ENQUEUED', 'RUNNING', 'WAITING_RETRY')
        """
    )
    suspend fun markRunning(
        operationId: String,
        attemptCount: Int,
        nowMillis: Long
    ): Int

    @Query(
        """
        UPDATE sync_operations
        SET pagesLoaded = :pagesLoaded,
            chatsLoaded = :chatsLoaded
        WHERE id = :operationId
          AND status = 'RUNNING'
        """
    )
    suspend fun updateProgress(
        operationId: String,
        pagesLoaded: Int,
        chatsLoaded: Int
    ): Int

    @Query(
        """
        UPDATE sync_operations
        SET status = :status,
            errorMessage = :errorMessage,
            finishedAtMillis = :finishedAtMillis
        WHERE id = :operationId
          AND status IN ('ENQUEUED', 'RUNNING', 'WAITING_RETRY')
        """
    )
    suspend fun updateState(
        operationId: String,
        status: String,
        errorMessage: String?,
        finishedAtMillis: Long?
    ): Int
}