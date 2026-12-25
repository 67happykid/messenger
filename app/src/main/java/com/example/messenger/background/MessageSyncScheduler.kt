package com.example.messenger.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

internal const val CHAT_ID = "chatId"
internal const val MESSAGE_ID = "messageId"
internal const val TITLE = "title"
internal const val PROFILE = "profile"

class MessageSyncScheduler(context: Context, val profile: String) {
    private val work by lazy { WorkManager.getInstance(context.applicationContext) }
    private val connected = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun start() {
        val periodic = PeriodicWorkRequestBuilder<MessageDirectoryWorker>(15, TimeUnit.MINUTES)
            .setInputData(workDataOf(PROFILE to profile))
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        work.enqueueUniquePeriodicWork(
            "messages-$profile",
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
    }

    private fun queueName(chatId: Int) = "outbox-$profile-$chatId"

    suspend fun send(chatId: Int, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<MessageSendWorker>()
            .setInputData(workDataOf(PROFILE to profile, CHAT_ID to chatId))
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        work.enqueueUniqueWork(queueName(chatId), policy, request).await()
    }

    suspend fun cancel(chatId: Int) {
        work.cancelUniqueWork(queueName(chatId)).await()
    }

    suspend fun sync(chatId: Int, title: String) {
        val input = workDataOf(PROFILE to profile, CHAT_ID to chatId, TITLE to title.take(128))
        val sync = OneTimeWorkRequestBuilder<MessageSyncWorker>()
            .setInputData(input)
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        val notify = OneTimeWorkRequestBuilder<MessageNotificationWorker>()
            .setInputData(input)
            .build()
        work.beginUniqueWork("inbox-$profile-$chatId", ExistingWorkPolicy.KEEP, sync)
            .then(notify).enqueue().await()
    }
}
