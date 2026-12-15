package com.example.messenger.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_queries")
data class ChatQueryEntity(
    @PrimaryKey
    val key: String,
    val nextCursor: String?,
    val lastRefreshAtMillis: Long
)