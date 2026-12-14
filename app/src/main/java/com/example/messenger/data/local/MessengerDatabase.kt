package com.example.messenger.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.messenger.data.local.dao.ChatDao
import com.example.messenger.data.local.dao.SyncOperationDao
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity
import com.example.messenger.data.local.entity.SyncOperationEntity
import com.example.messenger.data.local.entity.UserEntity

@Database(
    entities = [
        UserEntity::class,
        ChatEntity::class,
        ChatQueryEntity::class,
        ChatQueryItemEntity::class,
        SyncOperationEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class MessengerDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao

    abstract fun syncOperationDao(): SyncOperationDao
}