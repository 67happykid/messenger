package com.example.messenger.di

import javax.inject.Inject
import javax.inject.Provider
import android.content.Context
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.example.messenger.data.server.*
import com.example.messenger.domain.server.SyncScheduler

internal class ServerWorkerFactory @Inject constructor(
    private val repository: ServerRepositoryImpl,
    private val dao: ServerDao,
    private val scheduler: Provider<SyncScheduler>
) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
        when (workerClassName) {
            ServerSyncWorker::class.java.name -> ServerSyncWorker(appContext, workerParameters, repository, dao)
            ServerReportWorker::class.java.name -> ServerReportWorker(appContext, workerParameters, dao)
            PeriodicServerWorker::class.java.name -> PeriodicServerWorker(appContext, workerParameters, scheduler.get())
            else -> null
        }
}
