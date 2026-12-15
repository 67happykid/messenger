package com.example.messenger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

@Entity(
    tableName = "chats",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["peerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["peerId"])
    ]
)
data class ChatEntity(
    @PrimaryKey
    val id: Int,
    val title: String,
    val lastMessage: String,
    val peerId: Int?,
    @ColumnInfo(defaultValue = "''")
    val normalizedTitle: String
)