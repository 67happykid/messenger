package com.example.messenger.data.server

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.messenger.ui.server.toIssue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun ServerFailure.retryable() = this == ServerFailure.Unavailable ||
    this == ServerFailure.TimedOut || this == ServerFailure.ServerError || this is ServerFailure.RateLimited

class ServerSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = ServerSync.get(applicationContext).repository
        val dao = repository.dao
        val key = id.toString()
        val previous = dao.operation(key)
        if (previous?.status == SyncStatus.SUCCESS) return Result.success()
        if (previous?.status == SyncStatus.CANCELLED) return Result.failure()
        if (previous?.status == SyncStatus.FAILED) return Result.failure()
        val operation = SyncOperation(key, SyncStatus.RUNNING, runAttemptCount + 1)
        dao.record(operation)
        val error = when {
            previous != null && previous.retryAt > System.currentTimeMillis() ->
                ServerFailure.RateLimited(java.time.Instant.ofEpochMilli(previous.retryAt))
            Build.VERSION.SDK_INT >= 37 && applicationContext.checkSelfPermission(
                Manifest.permission.ACCESS_LOCAL_NETWORK
            ) != PackageManager.PERMISSION_GRANTED -> ServerFailure.Unauthorized
            else -> repository.refresh(operation) { count ->
                dao.record(operation.copy(completed = count))
                setProgress(workDataOf("completed" to count))
            }
        } ?: return Result.success()

        currentCoroutineContext().ensureActive()
        val retry = error.retryable() && runAttemptCount < 2
        val issue = error.toIssue()
        val message = if (error == ServerFailure.Unauthorized) "Нет доступа к серверу или локальной сети" else issue.message
        dao.record(operation.copy(
            status = if (retry) SyncStatus.RETRYING else SyncStatus.FAILED,
            message = message,
            retryAt = issue.retryAt?.toEpochMilli() ?: 0
        ))
        if (retry) return Result.retry()
        applicationContext.notifySync("Ошибка синхронизации", message)
        return Result.failure()
    }
}

class ServerReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("syncId") ?: return Result.failure()
        val result = ServerSync.get(applicationContext).repository.dao.operation(id) ?: return Result.failure()
        applicationContext.notifySync("Синхронизация завершена", "Серверов обновлено: ${result.completed}")
        return Result.success()
    }
}

private fun Context.notifySync(title: String, message: String) {
    val manager = getSystemService(NotificationManager::class.java)
    val channel = "server_sync"
    manager.createNotificationChannel(NotificationChannel(
        channel, "Синхронизация серверов", NotificationManager.IMPORTANCE_LOW
    ))
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val notification = NotificationCompat.Builder(this, channel)
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle(title)
        .setContentText(message)
        .setAutoCancel(true)
        .build()
    manager.notify(1010, notification)
}
