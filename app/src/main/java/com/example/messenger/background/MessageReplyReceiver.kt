package com.example.messenger.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.messenger.MessengerApplication
import com.example.messenger.data.repository.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MessageReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as MessengerApplication).container
        if (intent.getStringExtra(PROFILE) != container.scheduler.profile) return
        val chatId = intent.getIntExtra(CHAT_ID, -1)
        val id = intent.getStringExtra(LAST_ID) ?: return
        if (chatId <= 0 || intent.action !in setOf(REPLY, DISMISS)) return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_TEXT)?.toString()?.trim()
        if (intent.action == REPLY && text.isNullOrEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.action == REPLY) {
                    container.messageOutbox.queue(chatId, ChatMessage(text = requireNotNull(text)))
                }
                container.messageNotifications.clear(chatId, id)
            } finally {
                pending.finish()
            }
        }
    }
}
