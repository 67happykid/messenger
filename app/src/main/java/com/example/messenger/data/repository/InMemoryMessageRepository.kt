package com.example.messenger.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext


data class MessagePage(
    val messages: List<ChatMessage>,
    val nextCursor: MessageCursor?
)

class InMemoryMessageRepository(
    initialMessages: List<ChatMessage> = emptyList()
) {
    private val history = initialMessages.distinctBy { it.id }.sortedBy { it.cursor }.toMutableList()

    fun sendMessage(message: ChatMessage) {
        synchronized(history) {
            val index = history.binarySearchBy(message.cursor) { it.cursor }
            if (index < 0) history.add(-index - 1, message)
        }
    }

    suspend fun searchMessages(query: String): List<ChatMessage> {
        if (query.isBlank()) return emptyList()

        return withContext(Dispatchers.Default) {
            val snapshot = synchronized(history) { history.toList() }
            buildList {
                for (message in snapshot) {
                    ensureActive()
                    if (message.text.contains(query, ignoreCase = true)) add(message)
                }
            }
        }
    }

    suspend fun loadMessages(before: MessageCursor? = null, limit: Int = 20): MessagePage = synchronized(history) {
        require(limit > 0)
        val end = if (before == null) history.size else {
            val index = history.binarySearchBy(before) { it.cursor }
            if (index >= 0) index else -index - 1
        }
        val start = (end - limit).coerceAtLeast(0)
        val messages = history.subList(start, end).toList()
        val nextCursor = if (start > 0) messages.first().cursor else null
        MessagePage(messages, nextCursor)
    }
}