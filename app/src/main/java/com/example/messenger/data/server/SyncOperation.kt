package com.example.messenger.data.server

import androidx.room.Entity
import androidx.room.PrimaryKey

internal enum class SyncStatus { QUEUED, RUNNING, RETRYING, SUCCESS, FAILED, CANCELLED }

@Entity(tableName = "server_sync")
internal data class SyncOperation(
    @PrimaryKey val id: String,
    val status: SyncStatus = SyncStatus.QUEUED,
    val attempt: Int = 0,
    val completed: Int = 0,
    val message: String = "",
    val retryAt: Long = 0
)
