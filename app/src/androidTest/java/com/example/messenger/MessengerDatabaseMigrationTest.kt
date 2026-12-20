package com.example.messenger

import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.migration.MIGRATION_1_2
import org.junit.Assert
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry

@RunWith(AndroidJUnit4::class)
class MessengerDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MessengerDatabase::class.java,
        emptyList()
    )

    @Test
    fun migration1To2PreservesDataAndNormalizesTitles() {
        helper.createDatabase(TEST_DATABASE, 1).apply {
            execSQL(
                """
                INSERT INTO users (id, displayName)
                VALUES (101, 'Иван')
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO chats (id, title, lastMessage, peerId)
                VALUES (1, 'ИВАН', 'Ты на лекции?', 101)
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO chats (id, title, lastMessage, peerId)
                VALUES (5, 'ЧАТ С ГРУППОЙ', 'Привет всем!', NULL)
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO chat_queries (
                    `key`, nextCursor, lastRefreshAtMillis
                )
                VALUES ('test-query', 'next-page', 123456789)
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO chat_query_items (
                    queryKey, chatId, position
                )
                VALUES ('test-query', 1, 0)
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO chat_query_items (
                    queryKey, chatId, position
                )
                VALUES ('test-query', 5, 1)
                """.trimIndent()
            )

            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            2,
            true,
            MIGRATION_1_2
        )

        try {
            migrated.query(
                """
                SELECT
                    c.id,
                    c.title,
                    c.lastMessage,
                    c.normalizedTitle,
                    c.peerId,
                    u.displayName
                FROM chats AS c
                LEFT JOIN users AS u ON u.id = c.peerId
                ORDER BY c.id
                """.trimIndent()
            ).use { cursor ->
                Assert.assertEquals(2, cursor.count)

                Assert.assertTrue(cursor.moveToFirst())
                Assert.assertEquals(1, cursor.getInt(0))
                Assert.assertEquals("ИВАН", cursor.getString(1))
                Assert.assertEquals("Ты на лекции?", cursor.getString(2))
                Assert.assertEquals("иван", cursor.getString(3))
                Assert.assertEquals(101, cursor.getInt(4))
                Assert.assertEquals("Иван", cursor.getString(5))

                Assert.assertTrue(cursor.moveToNext())
                Assert.assertEquals(5, cursor.getInt(0))
                Assert.assertEquals("ЧАТ С ГРУППОЙ", cursor.getString(1))
                Assert.assertEquals("Привет всем!", cursor.getString(2))
                Assert.assertEquals("чат с группой", cursor.getString(3))
                Assert.assertTrue(cursor.isNull(4))
                Assert.assertTrue(cursor.isNull(5))

                Assert.assertFalse(cursor.moveToNext())
            }

            migrated.query(
                """
                SELECT nextCursor, lastRefreshAtMillis
                FROM chat_queries
                WHERE `key` = 'test-query'
                """.trimIndent()
            ).use { cursor ->
                Assert.assertTrue(cursor.moveToFirst())
                Assert.assertEquals("next-page", cursor.getString(0))
                Assert.assertEquals(123456789L, cursor.getLong(1))
            }

            migrated.query(
                """
                SELECT chatId, position
                FROM chat_query_items
                WHERE queryKey = 'test-query'
                ORDER BY position
                """.trimIndent()
            ).use { cursor ->
                Assert.assertEquals(2, cursor.count)

                Assert.assertTrue(cursor.moveToFirst())
                Assert.assertEquals(1, cursor.getInt(0))
                Assert.assertEquals(0, cursor.getInt(1))

                Assert.assertTrue(cursor.moveToNext())
                Assert.assertEquals(5, cursor.getInt(0))
                Assert.assertEquals(1, cursor.getInt(1))
            }

            migrated.query("PRAGMA foreign_key_check").use { cursor ->
                Assert.assertFalse(cursor.moveToFirst())
            }
        } finally {
            migrated.close()
        }
    }

    companion object {
        private const val TEST_DATABASE =
            "messenger-migration-test.db"
    }
}