package com.example.messenger.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "message_notices",
    primaryKeys = ["chatId", "id"],
    foreignKeys = [ForeignKey(
        entity = MessageEntity::class,
        parentColumns = ["chatId", "id"],
        childColumns = ["chatId", "id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class MessageNotice(
    val chatId: Int,
    val id: String,
    val title: String,
    @ColumnInfo(defaultValue = "0") val posted: Boolean = false
)

data class NoticeLine(
    val id: String,
    val title: String,
    val text: String,
    val sequence: Long,
    val posted: Boolean
)
