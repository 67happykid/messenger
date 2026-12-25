package com.example.messenger.data.server

import android.database.sqlite.SQLiteException
import com.example.messenger.ui.server.ServerInfo
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ServerRepository(
    private val api: ServerApi,
    private val local: LocalServerDataSource,
    private val clock: Clock = Clock.systemUTC()
) {
    val catalog = local.catalog
    val dao = local.dao
    private val lock = Mutex()

    suspend fun needsSync(): Boolean {
        val snapshot = catalog.first()
        return snapshot == null || snapshot.isStale(clock.millis()) || dao.pending().isNotEmpty()
    }

    // В учебном каталоге 15 серверов. Собираем полный снимок до начала транзакции.
    suspend fun refresh(
        operation: SyncOperation? = null,
        progress: suspend (Int) -> Unit = {}
    ): ServerFailure? = lock.withLock {
        val sent = dao.pending()
        if (sent.isNotEmpty()) {
            val changes = sent.associate { it.serverId to local.patch(it) }
            val response = api.send(changes)
            if (response is ServerResult.Failure) return@withLock response.error
        }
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
                progress(servers.size)
            }
            cursor = page.nextCursor
        } while (cursor != null)
        try {
            val success = operation?.copy(status = SyncStatus.SUCCESS, completed = servers.size)
            local.replace(servers, clock.millis(), sent, success)
            null
        } catch (_: SQLiteException) {
            ServerFailure.Storage
        }
    }

    suspend fun saveChanges(before: ServerInfo, after: ServerInfo?): ServerFailure? =
        try {
            local.saveChanges(before, after)
            null
        } catch (_: SQLiteException) {
            ServerFailure.Storage
        }
}
