package com.example.messenger.data.server

import android.content.Context
import androidx.work.*
import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import io.ktor.http.Url
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

internal class ServerSync private constructor(context: Context) {
    private val manager = WorkManager.getInstance(context)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val queueLock = Mutex()
    private val url = Url("http://127.0.0.1:8080/api/")
    private val client = createServerHttpClient(url, { DEMO_SERVER_TOKEN })
    val repository = ServerRepository(
        ServerApi(RemoteServerDataSource(client, url, retryHttp = false)),
        LocalServerDataSource(ServerDatabase.open(context))
    )
    private val dao = repository.dao

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<PeriodicServerWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setConstraints(network)
            .build()
        manager.enqueueUniquePeriodicWork("server-periodic", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    suspend fun requestAfterEdit() {
        if (request()) return
        // Правка могла попасть в Room уже после отправки предыдущего пакета.
        val chain = manager.getWorkInfosForUniqueWorkFlow(NAME).first { jobs ->
            jobs.all { it.state.isFinished }
        }
        if (chain.all { it.state == WorkInfo.State.SUCCEEDED } && dao.pending().isNotEmpty()) request()
    }

    // Таймер и кнопка ставят одну и ту же цепочку. При KEEP чужой UUID в Room не попадёт.
    suspend fun request(): Boolean = queueLock.withLock {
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

    suspend fun cancel() = queueLock.withLock {
        manager.cancelUniqueWork(NAME).await()
        reconcile()
    }

    suspend fun reconcile() {
        val last = dao.observeSync().first() ?: return
        if (last.status !in listOf(SyncStatus.QUEUED, SyncStatus.RUNNING, SyncStatus.RETRYING)) return
        val info = manager.getWorkInfoByIdFlow(java.util.UUID.fromString(last.id)).first()
        if (info == null || info.state.isFinished) {
            dao.finishInterrupted(last.id, if (info?.state == WorkInfo.State.FAILED) SyncStatus.FAILED else SyncStatus.CANCELLED)
        }
    }

    companion object {
        private const val NAME = "server-catalog-sync"
        private var instance: ServerSync? = null

        @Synchronized
        fun get(context: Context) = instance ?: ServerSync(context.applicationContext).also { instance = it }
    }
}

class PeriodicServerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        ServerSync.get(applicationContext).request()
        return Result.success()
    }
}
