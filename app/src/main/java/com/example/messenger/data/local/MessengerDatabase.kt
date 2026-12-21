package com.example.messenger.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.messenger.data.local.dao.ChatDao
import com.example.messenger.data.local.dao.MessageDao
import com.example.messenger.data.local.dao.SyncOperationDao
import com.example.messenger.data.local.entity.UserEntity
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageNotice
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.entity.SyncOperationEntity
import com.example.messenger.data.local.migration.LegacyMessages
import com.example.messenger.data.local.migration.messengerMigrations

@Database(
    entities = [
        UserEntity::class,
        ChatEntity::class,
        ChatQueryEntity::class,
        ChatQueryItemEntity::class,
        MessageThreadEntity::class,
        MessageEntity::class,
        MessageNotice::class,
        SyncOperationEntity::class
    ],
    version = 6,
    exportSchema = true
)
abstract class MessengerDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao

    abstract fun messageDao(): MessageDao

    abstract fun syncOperationDao(): SyncOperationDao
}

fun openMessengerDatabase(
    context: Context,
    peerDemo: Boolean
): MessengerDatabase {
    val app = context.applicationContext

    val name = if (peerDemo) {
        "messenger-peer.db"
    } else {
        "messenger.db"
    }

    val legacyName = if (peerDemo) {
        "messages-peer.db"
    } else {
        "messages.db"
    }

    val legacy = LegacyMessages(
        app.getDatabasePath(legacyName)
    )

    return Room.databaseBuilder(
        app,
        MessengerDatabase::class.java,
        name
    )
        .addMigrations(*messengerMigrations(legacy))
        .addCallback(legacy)
        .build()
}