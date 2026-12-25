package com.example.messenger.background

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.messenger.data.chat.MessageOutbox
import com.example.messenger.data.repository.ChatMessage
import kotlinx.coroutines.CoroutineScope
import com.example.messenger.di.MessageScope
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MessageReplyReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: MessageSyncScheduler
    @Inject lateinit var outbox: MessageOutbox
    @Inject lateinit var notifications: MessageNotifications
    @Inject @MessageScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getStringExtra(PROFILE) != scheduler.profile) return
        val chatId = intent.getIntExtra(CHAT_ID, -1)
        val id = intent.getStringExtra(LAST_ID) ?: return
        if (chatId <= 0 || intent.action !in setOf(REPLY, DISMISS)) return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_TEXT)?.toString()?.trim()
        if (intent.action == REPLY && text.isNullOrEmpty()) return
        val pending = goAsync()
        scope.launch {
            try {
                if (intent.action == REPLY) {
                    outbox.queue(chatId, ChatMessage(text = requireNotNull(text)))
                }
                notifications.clear(chatId, id)
            } finally {
                pending.finish()
            }
        }
    }
}
