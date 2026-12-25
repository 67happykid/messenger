package com.example.messenger.data.server

import javax.inject.Inject
import javax.inject.Singleton
import com.example.messenger.domain.server.*
import android.database.sqlite.SQLiteException
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class ServerRepositoryImpl @Inject constructor(
    private val api: ServerApi,
    private val local: LocalServerDataSource,
    private val clock: Clock = Clock.systemUTC()
) : ServerRepository {
    private val dao = local.dao
    override val catalog = local.catalog
    override val syncStatus = dao.observeSync().map { row ->
        row?.let { SyncProgress(it.status, it.completed, it.message, it.attempt, it.retryAt) }
    }
    private val lock = Mutex()

    override suspend fun needsSync(): Boolean {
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

    override suspend fun saveChanges(before: ServerInfo, after: ServerInfo?): ServerFailure? =
        try {
            local.saveChanges(before, after)
            null
        } catch (_: SQLiteException) {
            ServerFailure.Storage
        }
}
