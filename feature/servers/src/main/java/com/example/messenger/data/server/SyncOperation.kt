package com.example.messenger.data.server

import com.example.messenger.domain.server.*
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "server_sync")
internal data class SyncOperation(
    @PrimaryKey val id: String,
    val status: SyncStatus = SyncStatus.QUEUED,
    val attempt: Int = 0,
    val completed: Int = 0,
    val message: String = "",
    val retryAt: Long = 0
)
