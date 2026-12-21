package com.example.messenger.domain.usecase.message

import javax.inject.Inject
import com.example.messenger.domain.message.MessageError
import com.example.messenger.domain.message.MessageRepository

class SearchMessagesUseCase @Inject constructor(private val repository: MessageRepository) {
    fun normalize(input: String): String = input.trim()

    suspend operator fun invoke(chatId: Int, input: String): MessageError? {
        val query = normalize(input)
        if (query.isEmpty()) return null
        return repository.search(chatId, query)
    }
}