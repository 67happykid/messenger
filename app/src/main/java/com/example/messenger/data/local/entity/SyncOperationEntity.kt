package com.example.messenger.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_operations")
data class SyncOperationEntity(
    @PrimaryKey
    val id: String,
    val status: String,
    val pagesLoaded: Int,
    val chatsLoaded: Int,
    val attemptCount: Int,
    val createdAtMillis: Long,
    val startedAtMillis: Long?,
    val finishedAtMillis: Long?,
    val errorMessage: String?
) {
    companion object {
        const val STATUS_ENQUEUED = "ENQUEUED"
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_WAITING_RETRY = "WAITING_RETRY"
        const val STATUS_SUCCEEDED = "SUCCEEDED"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_CANCELLED = "CANCELLED"
    }
}