package com.example.messenger.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.messenger.MessengerApplication
import com.example.messenger.data.chat.MAX_ATTEMPTS
import com.example.messenger.data.chat.isTemporary
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError

abstract class MessageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    protected val container = (applicationContext as MessengerApplication).container
    protected val chatId = inputData.getInt(CHAT_ID, -1)

    final override suspend fun doWork(): Result {
        if (inputData.getString(PROFILE) != container.scheduler.profile) return Result.failure()
        return execute()
    }

    protected abstract suspend fun execute(): Result

    protected fun failed(error: NetworkError): Result =
        if (error.isTemporary() && runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry()
        else Result.failure()
}

class MessageSendWorker(context: Context, params: WorkerParameters) : MessageWorker(context, params) {
    override suspend fun execute(): Result {
        if (chatId <= 0) return Result.failure()
        val outbox = container.messageOutbox
        if (inputData.getString(MESSAGE_ID) != null) {
            outbox.restoreChat(chatId)
            return Result.success()
        }
        return if (outbox.drain(chatId)) Result.success() else Result.retry()
    }
}

class MessageDirectoryWorker(context: Context, params: WorkerParameters) : MessageWorker(context, params) {
    override suspend fun execute(): Result {
        container.messageOutbox.restoreQueue()
        val error = container.forEachChat { chat ->
            container.scheduler.sync(chat.id, chat.title)
        }
        return if (error == null) Result.success() else failed(error)
    }
}

class MessageSyncWorker(context: Context, params: WorkerParameters) : MessageWorker(context, params) {
    override suspend fun execute(): Result {
        val title = inputData.getString(TITLE) ?: return Result.failure()
        return when (val result = container.messageRepo.refresh(chatId, title)) {
            is LoadResult.Failure -> failed(result.error)
            is LoadResult.Success -> Result.success()
        }
    }
}

class MessageNotificationWorker(context: Context, params: WorkerParameters) : MessageWorker(context, params) {
    override suspend fun execute(): Result {
        container.messageNotifications.publish(chatId)
        return Result.success()
    }
}
