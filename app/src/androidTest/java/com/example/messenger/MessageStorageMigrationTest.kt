package com.example.messenger

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.migration.LegacyMessages
import com.example.messenger.data.local.migration.MIGRATION_1_2
import com.example.messenger.data.local.migration.messageMigration2To4
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageStorageMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "migration-test-${UUID.randomUUID()}"
    private val target = "$prefix-main.db"
    private val source = "$prefix-legacy.db"

    @After
    fun cleanup() {
        context.deleteDatabase(target)
        context.deleteDatabase(source)
    }

    @Test
    fun migrate1To2To4_preservesChatAndNormalizesTitleWithoutLegacyFile() {
        createChatDatabase(version = 1)
        openAndCheck { db ->
            checkChat(db)
            assertEquals(0, db.countMessages())
        }
    }

    @Test
    fun migrate2To4_preservesChatAndImportsLegacyV2OnlyOnce() {
        createChatDatabase(version = 2)
        createLegacyMessages(version = 2)
        openAndCheck { db ->
            checkChat(db)
            checkImportedMessages(db, expectedReason = "authorization")
            db.execSQL("UPDATE messages SET status = 'synced' WHERE id = 'outgoing'")
        }

        openAndCheck { db ->
            assertEquals(3, db.countMessages())
            db.query("SELECT status FROM messages WHERE id = 'outgoing'").use {
                assertTrue(it.moveToFirst())
                assertEquals("synced", it.getString(0))
            }
        }
    }

    @Test
    fun freshDatabase_importsLegacyV1WithoutFailureReason() {
        createLegacyMessages(version = 1)
        openAndCheck { db -> checkImportedMessages(db, expectedReason = null) }
    }

    private fun openAndCheck(check: (SupportSQLiteDatabase) -> Unit) {
        val legacy = LegacyMessages(context.getDatabasePath(source))
        val room = Room.databaseBuilder(context, MessengerDatabase::class.java, target)
            .addMigrations(MIGRATION_1_2, messageMigration2To4(legacy))
            .addCallback(legacy)
            .build()
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(4, db.version)
            db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            check(db)
        } finally {
            room.close()
        }
    }

    private fun createChatDatabase(version: Int) {
        context.openOrCreateDatabase(target, 0, null).use { db ->
            db.execSQL("CREATE TABLE users (id INTEGER NOT NULL PRIMARY KEY, displayName TEXT NOT NULL)")
            val normalized = if (version == 2) "normalizedTitle TEXT NOT NULL DEFAULT ''," else ""
            db.execSQL(
                """CREATE TABLE chats (
                    id INTEGER NOT NULL PRIMARY KEY, title TEXT NOT NULL,
                    lastMessage TEXT NOT NULL, peerId INTEGER, $normalized
                    FOREIGN KEY(peerId) REFERENCES users(id) ON DELETE SET NULL
                )"""
            )
            db.execSQL("CREATE INDEX index_chats_peerId ON chats(peerId)")
            db.execSQL(
                """CREATE TABLE chat_queries (
                    key TEXT NOT NULL PRIMARY KEY, nextCursor TEXT, lastRefreshAtMillis INTEGER NOT NULL
                )"""
            )
            db.execSQL(
                """CREATE TABLE chat_query_items (
                    queryKey TEXT NOT NULL, chatId INTEGER NOT NULL, position INTEGER NOT NULL,
                    PRIMARY KEY(queryKey, chatId),
                    FOREIGN KEY(queryKey) REFERENCES chat_queries(key) ON DELETE CASCADE,
                    FOREIGN KEY(chatId) REFERENCES chats(id) ON DELETE CASCADE
                )"""
            )
            db.execSQL("CREATE INDEX index_chat_query_items_chatId ON chat_query_items(chatId)")
            db.execSQL("CREATE UNIQUE INDEX index_chat_query_items_queryKey_position ON chat_query_items(queryKey, position)")
            db.execSQL("INSERT INTO users VALUES (101, 'Иван')")
            db.execSQL("INSERT INTO chats (id, title, lastMessage, peerId) VALUES (7, 'ИВАН', 'Привет', 101)")
            if (version == 2) db.execSQL("UPDATE chats SET normalizedTitle = 'иван'")
            db.execSQL("INSERT INTO chat_queries VALUES ('all', 'next', 123)")
            db.execSQL("INSERT INTO chat_query_items VALUES ('all', 7, 0)")
            db.version = version
        }
    }

    private fun createLegacyMessages(version: Int) {
        context.openOrCreateDatabase(source, 0, null).use { db ->
            db.execSQL(
                """CREATE TABLE message_threads (
                    chatId INTEGER NOT NULL PRIMARY KEY, generation TEXT, beforeCursor INTEGER,
                    afterCursor INTEGER NOT NULL, lastSyncMillis INTEGER
                )"""
            )
            val reason = if (version == 2) "failureReason TEXT," else ""
            db.execSQL(
                """CREATE TABLE messages (
                    chatId INTEGER NOT NULL, id TEXT NOT NULL, sequence INTEGER, text TEXT NOT NULL,
                    isFromMe INTEGER NOT NULL, timestamp INTEGER NOT NULL, status TEXT NOT NULL,
                    inHistory INTEGER NOT NULL, $reason PRIMARY KEY(chatId, id),
                    FOREIGN KEY(chatId) REFERENCES message_threads(chatId) ON DELETE CASCADE
                )"""
            )
            db.execSQL("INSERT INTO message_threads VALUES (7, 'gen', 10, 29, 1700000000000)")
            db.execSQL(
                """INSERT INTO messages (chatId, id, sequence, text, isFromMe, timestamp, status, inHistory)
                   VALUES (7, 'received', 29, 'Привет', 0, 100, 'synced', 1),
                          (7, 'outgoing', NULL, 'Ответ', 1, 200, 'pending', 1),
                          (7, 'failed', NULL, 'Повтор', 1, 300, 'failed', 1)"""
            )
            if (version == 2) db.execSQL("UPDATE messages SET failureReason = 'authorization' WHERE id = 'failed'")
            db.version = version
        }
    }

    private fun checkChat(db: SupportSQLiteDatabase) {
        db.query(
            """SELECT c.title, c.normalizedTitle, c.lastMessage, u.displayName, q.nextCursor
               FROM chats c JOIN users u ON u.id = c.peerId
               JOIN chat_query_items i ON i.chatId = c.id
               JOIN chat_queries q ON q.key = i.queryKey
               WHERE c.id = 7 AND q.key = 'all'"""
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("ИВАН", it.getString(0))
            assertEquals("иван", it.getString(1))
            assertEquals("Привет", it.getString(2))
            assertEquals("Иван", it.getString(3))
            assertEquals("next", it.getString(4))
        }
    }

    private fun checkImportedMessages(db: SupportSQLiteDatabase, expectedReason: String?) {
        db.query("SELECT generation, beforeCursor, afterCursor, lastSyncMillis FROM message_threads WHERE chatId = 7").use {
            assertTrue(it.moveToFirst())
            assertEquals("gen", it.getString(0))
            assertEquals(10, it.getInt(1))
            assertEquals(29, it.getInt(2))
            assertEquals(1700000000000L, it.getLong(3))
        }
        db.query("SELECT text, status, sequence, failureReason FROM messages WHERE chatId = 7 ORDER BY timestamp").use {
            assertEquals(3, it.count)
            assertTrue(it.moveToFirst())
            assertEquals("Привет", it.getString(0))
            assertEquals("synced", it.getString(1))
            assertEquals(29, it.getInt(2))
            assertTrue(it.moveToNext())
            assertEquals("Ответ", it.getString(0))
            assertEquals("pending", it.getString(1))
            assertTrue(it.isNull(2))
            assertTrue(it.moveToNext())
            assertEquals("failed", it.getString(1))
            assertEquals(expectedReason, if (it.isNull(3)) null else it.getString(3))
        }
    }

    private fun SupportSQLiteDatabase.countMessages(): Int =
        query("SELECT COUNT(*) FROM messages").use {
            assertTrue(it.moveToFirst())
            it.getInt(0)
        }
}
