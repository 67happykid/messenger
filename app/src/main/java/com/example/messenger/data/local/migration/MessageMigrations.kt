package com.example.messenger.data.local.migration

import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

internal fun messageMigration2To4(legacy: LegacyMessages) = object : Migration(2, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE message_threads (
                chatId INTEGER NOT NULL PRIMARY KEY,
                generation TEXT,
                beforeCursor INTEGER,
                afterCursor INTEGER NOT NULL,
                lastSyncMillis INTEGER
            )
            """
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                chatId INTEGER NOT NULL,
                id TEXT NOT NULL,
                sequence INTEGER,
                text TEXT NOT NULL,
                isFromMe INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                status TEXT NOT NULL,
                inHistory INTEGER NOT NULL,
                failureReason TEXT,
                PRIMARY KEY(chatId, id),
                FOREIGN KEY(chatId) REFERENCES message_threads(chatId) ON DELETE CASCADE
            )
            """
        )
        db.execSQL("CREATE INDEX index_messages_chatId ON messages(chatId)")
        legacy.copyInto(db)
    }
}

internal class LegacyMessages(private val file: File) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) = copyInto(db)

    fun copyInto(db: SupportSQLiteDatabase) {
        if (!file.isFile || file.length() == 0L) return
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
            require(old.version in 1..2) { "Unsupported legacy messages schema" }
            copyRows(old, db, "message_threads", "chatId, generation, beforeCursor, afterCursor, lastSyncMillis")
            val fields = "chatId, id, sequence, text, isFromMe, timestamp, status, inHistory"
            copyRows(old, db, "messages", if (old.version == 1) fields else "$fields, failureReason")
        }
    }

    private fun copyRows(old: SQLiteDatabase, db: SupportSQLiteDatabase, table: String, fields: String) {
        old.rawQuery("SELECT $fields FROM $table", null).use { rows ->
            val values = List(rows.columnCount) { "?" }.joinToString()
            db.compileStatement("INSERT INTO $table ($fields) VALUES ($values)").use { insert ->
                while (rows.moveToNext()) {
                    for (column in 0 until rows.columnCount) {
                        when (rows.getType(column)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> insert.bindNull(column + 1)
                            android.database.Cursor.FIELD_TYPE_INTEGER -> insert.bindLong(column + 1, rows.getLong(column))
                            else -> insert.bindString(column + 1, rows.getString(column))
                        }
                    }
                    insert.executeInsert()
                }
            }
        }
    }
}

val MESSAGE_MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN attemptCount INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN uncertain INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN retryAfter INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """CREATE TABLE message_notices (
                chatId INTEGER NOT NULL,
                id TEXT NOT NULL,
                title TEXT NOT NULL,
                posted INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(chatId, id),
                FOREIGN KEY(chatId, id) REFERENCES messages(chatId, id) ON DELETE CASCADE
            )"""
        )
    }
}
