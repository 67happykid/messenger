package com.example.messenger.data.server

import javax.inject.Inject
import javax.inject.Singleton
import com.example.messenger.domain.server.*
import android.content.Context
import androidx.work.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

@Singleton
internal class ServerSync @Inject constructor(
    private val manager: WorkManager,
    private val dao: ServerDao
) : SyncScheduler {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val queueLock = Mutex()

    override fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<PeriodicServerWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setConstraints(network)
            .build()
        manager.enqueueUniquePeriodicWork("server-periodic", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override suspend fun requestAfterEdit() {
        if (request()) return
        // Правка могла попасть в Room уже после отправки предыдущего пакета.
        val chain = manager.getWorkInfosForUniqueWorkFlow(NAME).first { jobs ->
            jobs.all { it.state.isFinished }
        }
        if (chain.all { it.state == WorkInfo.State.SUCCEEDED } && dao.pending().isNotEmpty()) request()
    }

    // Таймер и кнопка ставят одну и ту же цепочку. При KEEP чужой UUID в Room не попадёт.
    override suspend fun request(): Boolean = queueLock.withLock {
        val retryAt = dao.observeSync().first()?.retryAt ?: 0
        val wait = (retryAt - System.currentTimeMillis()).coerceAtLeast(0)
        val work = OneTimeWorkRequestBuilder<ServerSyncWorker>()
            .setInitialDelay(wait, TimeUnit.MILLISECONDS)
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val report = OneTimeWorkRequestBuilder<ServerReportWorker>()
            .setInputData(workDataOf("syncId" to work.id.toString())).build()
        manager.beginUniqueWork(NAME, ExistingWorkPolicy.KEEP, work)
            .then(report).enqueue().await()
        if (manager.getWorkInfoByIdFlow(work.id).first() == null) return@withLock false
        dao.enqueue(SyncOperation(work.id.toString()))
        dao.trimHistory()
        true
    }

    override suspend fun cancel() = queueLock.withLock {
        manager.cancelUniqueWork(NAME).await()
        reconcile()
    }

    override suspend fun reconcile() {
        val last = dao.observeSync().first() ?: return
        if (last.status !in listOf(SyncStatus.QUEUED, SyncStatus.RUNNING, SyncStatus.RETRYING)) return
        val info = manager.getWorkInfoByIdFlow(java.util.UUID.fromString(last.id)).first()
        if (info == null || info.state.isFinished) {
            dao.finishInterrupted(last.id, if (info?.state == WorkInfo.State.FAILED) SyncStatus.FAILED else SyncStatus.CANCELLED)
        }
    }

    companion object {
        private const val NAME = "server-catalog-sync"
    }
}

internal class PeriodicServerWorker(
    context: Context, params: WorkerParameters, private val scheduler: SyncScheduler
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        scheduler.request()
        return Result.success()
    }
}
