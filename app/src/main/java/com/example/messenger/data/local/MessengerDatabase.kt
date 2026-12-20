package com.example.messenger.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import android.content.Context
import androidx.room.Room
import com.example.messenger.data.local.dao.MessageDao
import com.example.messenger.data.local.entity.MessageEntity
import com.example.messenger.data.local.entity.MessageNotice
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.migration.MESSAGE_MIGRATION_4_5
import com.example.messenger.data.local.migration.MIGRATION_1_2
import com.example.messenger.data.local.migration.messageMigration2To4
import com.example.messenger.data.local.migration.LegacyMessages
import com.example.messenger.data.local.entity.ChatEntity
import com.example.messenger.data.local.entity.ChatQueryEntity
import com.example.messenger.data.local.entity.ChatQueryItemEntity
import com.example.messenger.data.local.entity.UserEntity

@Database(
    entities = [
        UserEntity::class,
        ChatEntity::class,
        ChatQueryEntity::class,
        ChatQueryItemEntity::class,
        MessageThreadEntity::class,
        MessageEntity::class,
        MessageNotice::class,
    ],
    version = 5,
    exportSchema = true
)
abstract class MessengerDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
}

fun openMessengerDatabase(context: Context, peerDemo: Boolean): MessengerDatabase {
    val app = context.applicationContext
    val name = if (peerDemo) "messenger-peer.db" else "messenger.db"
    val legacy = LegacyMessages(app.getDatabasePath(if (peerDemo) "messages-peer.db" else "messages.db"))
    return Room.databaseBuilder(app, MessengerDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2, messageMigration2To4(legacy), MESSAGE_MIGRATION_4_5)
        .addCallback(legacy)
        .build()
}
