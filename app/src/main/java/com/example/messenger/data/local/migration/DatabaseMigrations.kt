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

internal fun messengerMigrations(
    legacy: LegacyMessages
): Array<Migration> = arrayOf(
    MIGRATION_1_2,
    MIGRATION_2_3,
    messageMigration2To4(legacy),
    messageMigration3To5(legacy),
    MIGRATION_4_5,
    MIGRATION_5_6
)

internal fun messageMigration3To5(
    legacy: LegacyMessages
) = object : Migration(3, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        messageMigration2To4(legacy).migrate(db)
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_2_3.migrate(db)
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_2_3.migrate(db)
        val hasNotices = db.query(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'message_notices'"
        ).use { it.moveToFirst() }
        if (!hasNotices) MESSAGE_MIGRATION_4_5.migrate(db)
    }
}
