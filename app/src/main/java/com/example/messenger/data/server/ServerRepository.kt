package com.example.messenger.data.server

import android.database.sqlite.SQLiteException
import com.example.messenger.ui.server.ServerInfo
import java.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ServerRepository(
    private val api: ServerApi,
    private val local: LocalServerDataSource,
    private val clock: Clock = Clock.systemUTC()
) {
    val catalog = local.catalog
    private val lock = Mutex()

    // В учебном каталоге 15 серверов. Собираем полный снимок до начала транзакции.
    suspend fun refresh(): ServerFailure? = lock.withLock {
        val servers = mutableListOf<ServerInfo>()
        val cursors = mutableSetOf<String?>()
        val ids = mutableSetOf<Int>()
        var cursor: String? = null
        do {
            if (!cursors.add(cursor)) return@withLock ServerFailure.InvalidData
            val page = when (val result = api.search("", false, cursor)) {
                is ServerResult.Failure -> return@withLock result.error
                is ServerResult.Success -> result.value
            }
            for (summary in page.items) {
                if (!ids.add(summary.id)) return@withLock ServerFailure.InvalidData
                when (val result = api.details(summary.id)) {
                    is ServerResult.Failure -> return@withLock result.error
                    is ServerResult.Success -> servers.add(result.value)
                }
            }
            cursor = page.nextCursor
        } while (cursor != null)
        try {
            local.replace(servers, clock.millis())
            null
        } catch (_: SQLiteException) {
            ServerFailure.Storage
        }
    }

    // API ЛР8 доступен только для чтения. Проверяем доступность перед локальной правкой.
    suspend fun saveChanges(before: ServerInfo, after: ServerInfo?): ServerFailure? = lock.withLock {
        when (val result = api.details(before.id)) {
            is ServerResult.Failure -> result.error
            is ServerResult.Success -> try {
                local.saveChanges(before, after)
                null
            } catch (_: SQLiteException) {
                ServerFailure.Storage
            }
        }
    }
}
