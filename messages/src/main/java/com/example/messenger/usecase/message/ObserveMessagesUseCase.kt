package com.example.messenger.domain.usecase.message

import javax.inject.Inject
import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageRepository
import com.example.messenger.domain.message.MessageStatus
import com.example.messenger.domain.message.cursor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class MessageSelection(
    val history: List<Message>,
    val query: String,
    val matches: List<Message>,
    val pendingIds: Set<String>,
    val cancellableIds: Set<String>,
    val failedIds: Set<String>,
    val lastSyncMillis: Long?,
    val hasOlder: Boolean
)

class ObserveMessagesUseCase @Inject constructor(private val repository: MessageRepository) {
    operator fun invoke(chatId: Int, queries: Flow<String>): Flow<MessageSelection> {
        val ordered = repository.observe(chatId).map { thread ->
            thread to thread?.messages.orEmpty().sortedBy { it.cursor }
        }
        return combine(ordered, queries.distinctUntilChanged()) { (thread, rows), query ->
            MessageSelection(
                history = rows.filter { it.inHistory },
                query = query,
                matches = if (query.isBlank()) emptyList() else rows.filter {
                    it.text.contains(query, ignoreCase = true)
                },
                pendingIds = rows.filter { it.isPending }.mapTo(mutableSetOf()) { it.id },
                cancellableIds = rows.filter { it.canCancel }.mapTo(mutableSetOf()) { it.id },
                failedIds = rows.filter { it.isFromMe && it.status == MessageStatus.FAILED }.mapTo(mutableSetOf()) { it.id },
                lastSyncMillis = thread?.lastSyncMillis,
                hasOlder = thread?.hasOlder == true
            )
        }
    }
}