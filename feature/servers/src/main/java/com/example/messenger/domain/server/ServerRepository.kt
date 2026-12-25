package com.example.messenger.domain.server

import java.time.Instant
import kotlinx.coroutines.flow.Flow

internal interface ServerRepository {
    val catalog: Flow<ServerCatalog?>
    val syncStatus: Flow<SyncProgress?>
    suspend fun needsSync(): Boolean
    suspend fun saveChanges(before: ServerInfo, after: ServerInfo?): ServerFailure?
}

internal interface SyncScheduler {
    fun schedulePeriodic()
    suspend fun request(): Boolean
    suspend fun requestAfterEdit()
    suspend fun cancel()
    suspend fun reconcile()
}

internal interface SortPreferences {
    val byName: Flow<Boolean>
    suspend fun setByName(value: Boolean)
}

internal enum class SyncStatus { QUEUED, RUNNING, RETRYING, SUCCESS, FAILED, CANCELLED }

internal data class SyncProgress(
    val status: SyncStatus,
    val completed: Int,
    val message: String,
    val attempt: Int,
    val retryAt: Long
)

internal sealed interface ServerFailure {
    data object Storage : ServerFailure
    data object Unauthorized : ServerFailure
    data object NotFound : ServerFailure
    data class Conflict(val staleCursor: Boolean) : ServerFailure
    data class RateLimited(val retryAt: Instant) : ServerFailure
    data object ServerError : ServerFailure
    data object Unavailable : ServerFailure
    data object TimedOut : ServerFailure
    data object InvalidData : ServerFailure
}

internal fun ServerFailure.description(): String = when (this) {
    ServerFailure.Storage -> "Ошибка записи в базу"
    ServerFailure.Unauthorized -> "Сеанс истёк. Войдите снова."
    ServerFailure.NotFound -> "Сервер не найден"
    is ServerFailure.Conflict -> if (staleCursor) "Список серверов изменился" else "Конфликт данных на сервере"
    is ServerFailure.RateLimited -> "Слишком много запросов. Подождите."
    ServerFailure.ServerError -> "Ошибка сервера"
    ServerFailure.Unavailable -> "Не удалось связаться с сервером"
    ServerFailure.TimedOut -> "Сервер не ответил вовремя"
    ServerFailure.InvalidData -> "Не удалось прочитать данные сервера"
}
