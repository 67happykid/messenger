package com.example.messenger.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.hilt.work.HiltWorker
import com.example.messenger.data.chat.MessageOutbox
import com.example.messenger.data.sync.MessageSyncCoordinator
import com.example.messenger.domain.message.MessageError
import com.example.messenger.domain.message.MessageRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.example.messenger.data.chat.MAX_ATTEMPTS
import com.example.messenger.data.chat.isTemporary
import com.example.messenger.domain.NetworkError

abstract class MessageWorker(
    context: Context,
    params: WorkerParameters,
    protected val scheduler: MessageSyncScheduler
) : CoroutineWorker(context, params) {
    protected val chatId = inputData.getInt(CHAT_ID, -1)

    final override suspend fun doWork(): Result {
        if (inputData.getString(PROFILE) != scheduler.profile) return Result.failure()
        return execute()
    }

    protected abstract suspend fun execute(): Result

    protected fun failed(error: NetworkError): Result =
        if (error.isTemporary() && runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry()
        else Result.failure()
}

@HiltWorker
class MessageSendWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    scheduler: MessageSyncScheduler,
    private val outbox: MessageOutbox
) : MessageWorker(context, params, scheduler) {
    override suspend fun execute(): Result {
        if (chatId <= 0) return Result.failure()
        if (inputData.getString(MESSAGE_ID) != null) {
            outbox.restoreChat(chatId)
            return Result.success()
        }
        return if (outbox.drain(chatId)) Result.success() else Result.retry()
    }
}

@HiltWorker
class MessageDirectoryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    scheduler: MessageSyncScheduler,
    private val sync: MessageSyncCoordinator,
    private val outbox: MessageOutbox
) : MessageWorker(context, params, scheduler) {
    override suspend fun execute(): Result {
        outbox.restoreQueue()
        val error = sync.forEachChat { chat ->
            scheduler.sync(chat.id, chat.title)
        }
        return if (error == null) Result.success() else failed(error)
    }
}

@HiltWorker
class MessageSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    scheduler: MessageSyncScheduler,
    private val repo: MessageRepository
) : MessageWorker(context, params, scheduler) {
    override suspend fun execute(): Result {
        val title = inputData.getString(TITLE) ?: return Result.failure()
        if (chatId <= 0) return Result.failure()
        return when (repo.refresh(chatId, title)) {
            null -> Result.success()
            MessageError.Connection, MessageError.Timeout, MessageError.Unavailable, MessageError.RateLimited ->
                if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.failure()
            else -> Result.failure()
        }
    }
}

@HiltWorker
class MessageNotificationWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    scheduler: MessageSyncScheduler,
    private val notifications: MessageNotifications
) : MessageWorker(context, params, scheduler) {
    override suspend fun execute(): Result {
        notifications.publish(chatId)
        return Result.success()
    }
}
