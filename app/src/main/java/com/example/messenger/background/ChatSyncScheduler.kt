package com.example.messenger.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.messenger.data.local.dao.SyncOperationDao
import com.example.messenger.data.local.entity.SyncOperationEntity
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ChatSyncScheduler(
    context: Context,
    private val operationDao: SyncOperationDao
) {

    private val workManager =
        WorkManager.getInstance(context.applicationContext)

    private val schedulingMutex = Mutex()

    suspend fun start(): UUID = withContext(Dispatchers.IO) {
        schedulingMutex.withLock {
            restoreLocked()

            val activeWork = findActiveWork()

            if (activeWork != null) {
                return@withLock activeWork.id
            }

            val request = createRequest()

            operationDao.save(
                SyncOperationEntity(
                    id = request.id.toString(),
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

            enqueue(request)
            request.id
        }
    }

    suspend fun cancel(
        operationId: String
    ) = withContext(Dispatchers.IO) {
        schedulingMutex.withLock {
            workManager.cancelWorkById(
                UUID.fromString(operationId)
            ).result.get()

            restoreLocked()
        }
    }

    suspend fun restore() = withContext(Dispatchers.IO) {
        schedulingMutex.withLock {
            restoreLocked()
        }
    }

    fun observeLatest(): Flow<SyncOperationEntity?> =
        channelFlow {
            launch {
                workManager
                    .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)
                    .collect {
                        restore()
                    }
            }

            operationDao.observeLatest().collect { operation ->
                send(operation)
            }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    private suspend fun restoreLocked() {
        for (operation in operationDao.readUnfinished()) {
            val workId = UUID.fromString(operation.id)

            val info = workManager
                .getWorkInfoById(workId)
                .get()

            when (info?.state) {
                WorkInfo.State.SUCCEEDED -> {
                    finish(
                        operation.id,
                        SyncOperationEntity.STATUS_SUCCEEDED,
                        null
                    )
                }

                WorkInfo.State.FAILED -> {
                    finish(
                        operation.id,
                        SyncOperationEntity.STATUS_FAILED,
                        info.outputData.getString(
                            ChatSyncWorker.KEY_ERROR_MESSAGE
                        ) ?: "Синхронизация завершилась ошибкой"
                    )
                }

                WorkInfo.State.CANCELLED -> {
                    finish(
                        operation.id,
                        SyncOperationEntity.STATUS_CANCELLED,
                        null
                    )
                }

                null -> {
                    restoreMissingWork(operation)
                }

                else -> {
                    // Работа ещё существует и не завершена.
                    // Прогресс и состояние выполнения пишет Worker.
                }
            }
        }
    }

    private suspend fun restoreMissingWork(
        operation: SyncOperationEntity
    ) {
        if (
            operation.status ==
            SyncOperationEntity.STATUS_ENQUEUED &&
            operation.attemptCount == 0
        ) {
            val activeWork = findActiveWork()

            if (activeWork == null) {
                enqueue(
                    createRequest(UUID.fromString(operation.id))
                )
            } else {
                finish(
                    operation.id,
                    SyncOperationEntity.STATUS_CANCELLED,
                    "Уже существует другая задача синхронизации"
                )
            }
        } else {
            finish(
                operation.id,
                SyncOperationEntity.STATUS_FAILED,
                "Сведения о фоновой задаче недоступны. Повторите синхронизацию"
            )
        }
    }

    private suspend fun findActiveWork(): WorkInfo? {
        return workManager
            .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)
            .first()
            .firstOrNull { info ->
                !info.state.isFinished
            }
    }

    private suspend fun finish(
        operationId: String,
        status: String,
        message: String?
    ) {
        operationDao.updateState(
            operationId = operationId,
            status = status,
            errorMessage = message,
            finishedAtMillis = System.currentTimeMillis()
        )
    }

    private fun createRequest(
        workId: UUID = UUID.randomUUID()
    ): OneTimeWorkRequest {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        return OneTimeWorkRequestBuilder<ChatSyncWorker>()
            .setId(workId)
            .setInitialDelay(15, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .addTag(WORK_TAG)
            .build()
    }

    private fun enqueue(
        request: OneTimeWorkRequest
    ) {
        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        ).result.get()
    }

    fun observeWorkInfos(): Flow<List<WorkInfo>> {
        return workManager.getWorkInfosForUniqueWorkFlow(
            UNIQUE_WORK_NAME
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME =
            "messenger-chat-sync"

        private const val WORK_TAG =
            "chat-sync"
    }
}