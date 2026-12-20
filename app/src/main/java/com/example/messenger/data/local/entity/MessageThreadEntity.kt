package com.example.messenger.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "message_threads")
data class MessageThreadEntity(
    @PrimaryKey val chatId: Int,
    val generation: String? = null,
    val beforeCursor: Long? = null,
    val afterCursor: Long = 0,
    val lastSyncMillis: Long? = null
)
