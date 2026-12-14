package com.example.messenger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "chat_query_items",
    primaryKeys = ["queryKey", "chatId"],
    foreignKeys = [
        ForeignKey(
            entity = ChatQueryEntity::class,
            parentColumns = ["key"],
            childColumns = ["queryKey"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["chatId"]),
        Index(
            value = ["queryKey", "position"],
            unique = true
        )
    ]
)
data class ChatQueryItemEntity(
    val queryKey: String,
    val chatId: Int,
    val position: Int
)