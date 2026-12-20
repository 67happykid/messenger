package com.example.messenger.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "messages",
    primaryKeys = ["chatId", "id"],
    foreignKeys = [ForeignKey(
        entity = MessageThreadEntity::class, parentColumns = ["chatId"],
        childColumns = ["chatId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("chatId")]
)
data class MessageEntity(
    val chatId: Int,
    val id: String,
    val sequence: Long?,
    val text: String,
    val isFromMe: Boolean,
    val timestamp: Long,
    val status: String,
    val inHistory: Boolean,
    val failureReason: String? = null,
    @ColumnInfo(defaultValue = "0") val attemptCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val uncertain: Boolean = false,
    @ColumnInfo(defaultValue = "0") val retryAfter: Long = 0
)
