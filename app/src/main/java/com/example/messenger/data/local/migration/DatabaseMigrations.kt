package com.example.messenger.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.Locale

val MIGRATION_1_2 = object : Migration(1, 2) {

    override fun migrate(
        database: SupportSQLiteDatabase
    ) {
        database.execSQL(
            """
            ALTER TABLE chats
            ADD COLUMN normalizedTitle TEXT NOT NULL DEFAULT ''
            """.trimIndent()
        )

        val existingChats = buildList {
            database.query(
                "SELECT id, title FROM chats"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    add(
                        cursor.getInt(0) to cursor.getString(1)
                    )
                }
            }
        }

        existingChats.forEach { (id, title) ->
            database.execSQL(
                """
                UPDATE chats
                SET normalizedTitle = ?
                WHERE id = ?
                """.trimIndent(),
                arrayOf<Any>(
                    title.lowercase(Locale.ROOT),
                    id
                )
            )
        }
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {

    override fun migrate(
        database: SupportSQLiteDatabase
    ) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_operations (
                id TEXT NOT NULL,
                status TEXT NOT NULL,
                pagesLoaded INTEGER NOT NULL,
                chatsLoaded INTEGER NOT NULL,
                attemptCount INTEGER NOT NULL,
                createdAtMillis INTEGER NOT NULL,
                startedAtMillis INTEGER,
                finishedAtMillis INTEGER,
                errorMessage TEXT,
                PRIMARY KEY(id)
            )
            """.trimIndent()
        )
    }
}