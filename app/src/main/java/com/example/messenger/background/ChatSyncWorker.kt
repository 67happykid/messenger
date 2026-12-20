package com.example.messenger.background

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.messenger.data.local.entity.SyncOperationEntity
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import androidx.hilt.work.HiltWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.example.messenger.data.local.dao.SyncOperationDao
import com.example.messenger.data.sync.ChatSyncRepo
import kotlin.time.Duration.Companion.minutes

@HiltWorker
class ChatSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val operationDao: SyncOperationDao,
    private val chatSyncRepo: ChatSyncRepo
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val operationId = id.toString()

        Log.i(
            TAG,
            "Worker начал синхронизацию: $operationId, " +
                    "попытка: ${runAttemptCount + 1}"
        )

        if (operationDao.read(operationId) == null) {
            operationDao.save(
                SyncOperationEntity(
                    id = operationId,
                    status = SyncOperationEntity.STATUS_ENQUEUED,
                    pagesLoaded = 0,
                    chatsLoaded = 0,
                    attemptCount = 0,
                    createdAtMillis = System.currentTimeMillis(),
                    startedAtMillis = null,
                    finishedAtMillis = null,
                    errorMessage = null
                )
            )
        }

        val updatedRows = operationDao.markRunning(
            operationId = operationId,
            attemptCount = runAttemptCount + 1,
            nowMillis = System.currentTimeMillis()
        )

        if (updatedRows == 0) {
            return Result.failure()
        }

        if (runAttemptCount >= MAX_ATTEMPTS) {
            return fail(
                operationId,
                "Достигнут предел попыток синхронизации"
            )
        }

        return try {
            val syncResult = withTimeoutOrNull(ATTEMPT_TIMEOUT) {
                chatSyncRepo.synchronize { pages, chats ->
                    currentCoroutineContext().ensureActive()

                    val rows = operationDao.updateProgress(
                        operationId = operationId,
                        pagesLoaded = pages,
                        chatsLoaded = chats
                    )

                    if (rows == 0) {
                        throw CancellationException(
                            "Операция больше не выполняется"
                        )
                    }

                    setProgress(
                        workDataOf(
                            KEY_PAGES_LOADED to pages,
                            KEY_CHATS_LOADED to chats
                        )
                    )
                }
            } ?: LoadResult.Failure(NetworkError.Timeout)

            when (syncResult) {
                is LoadResult.Success -> {
                    operationDao.updateState(
                        operationId = operationId,
                        status = SyncOperationEntity.STATUS_SUCCEEDED,
                        errorMessage = null,
                        finishedAtMillis = System.currentTimeMillis()
                    )

                    Log.i(
                        TAG,
                        "Синхронизация завершена: $operationId, " +
                                "чатов: ${syncResult.value}"
                    )

                    ChatSyncNotifications.showResult(
                        context = applicationContext,
                        operationId = operationId,
                        success = true,
                        message = "Получено чатов: ${syncResult.value}. " +
                                "Данные сохранены на устройстве."
                    )

                    Result.success(
                        workDataOf(
                            KEY_CHATS_LOADED to syncResult.value
                        )
                    )
                }

                is LoadResult.Failure -> {
                    handleFailure(
                        operationId,
                        syncResult.error
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            currentCoroutineContext().ensureActive()

            Log.e(
                TAG,
                "Ошибка синхронизации $operationId",
                exception
            )

            fail(
                operationId,
                "Не удалось выполнить синхронизацию"
            )
        }
    }

    private suspend fun handleFailure(
        operationId: String,
        error: NetworkError
    ): Result {
        val message = when (error) {
            NetworkError.Connection ->
                "Не удалось соединиться с сервером"

            NetworkError.Timeout ->
                "Превышено время ожидания"

            NetworkError.Unavailable ->
                "Сервер недоступен"

            NetworkError.Unauthorized ->
                "Требуется авторизация"

            NetworkError.NotFound ->
                "Адрес синхронизации не найден"

            NetworkError.InvalidData ->
                "Сервер вернул некорректные данные"

            is NetworkError.Conflict ->
                "Конфликт данных. Повторите синхронизацию позже"

            is NetworkError.RateLimited ->
                "Слишком много запросов. Повторите синхронизацию позже"
        }

        val canRetry =
            error == NetworkError.Connection ||
                    error == NetworkError.Timeout ||
                    error == NetworkError.Unavailable

        if (canRetry && runAttemptCount < MAX_ATTEMPTS - 1) {
            operationDao.updateState(
                operationId = operationId,
                status = SyncOperationEntity.STATUS_WAITING_RETRY,
                errorMessage = message,
                finishedAtMillis = null
            )

            return Result.retry()
        }

        return fail(operationId, message)
    }

    private suspend fun fail(
        operationId: String,
        message: String
    ): Result {
        operationDao.updateState(
            operationId = operationId,
            status = SyncOperationEntity.STATUS_FAILED,
            errorMessage = message,
            finishedAtMillis = System.currentTimeMillis()
        )

        ChatSyncNotifications.showResult(
            context = applicationContext,
            operationId = operationId,
            success = false,
            message = message
        )

        return Result.failure(
            workDataOf(KEY_ERROR_MESSAGE to message)
        )
    }

    companion object {
        const val KEY_PAGES_LOADED = "pages_loaded"
        const val KEY_CHATS_LOADED = "chats_loaded"
        const val KEY_ERROR_MESSAGE = "error_message"

        private const val TAG = "ChatSyncWorker"
        private const val MAX_ATTEMPTS = 3
        private val ATTEMPT_TIMEOUT = 2.minutes
    }
}