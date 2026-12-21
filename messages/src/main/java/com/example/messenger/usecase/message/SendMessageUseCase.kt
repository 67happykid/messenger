package com.example.messenger.domain.usecase.message

import javax.inject.Inject
import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageRepository
import com.example.messenger.domain.message.MessageStatus
import java.time.Clock

class SendMessageUseCase @Inject constructor(
    private val repository: MessageRepository,
    private val clock: Clock
) {
    operator fun invoke(chatId: Int, draft: String): Boolean {
        val text = draft.trim()
        if (text.isEmpty()) return false
        repository.enqueue(chatId, Message(text = text, timestamp = clock.millis(), status = MessageStatus.PENDING))
        return true
    }
}
