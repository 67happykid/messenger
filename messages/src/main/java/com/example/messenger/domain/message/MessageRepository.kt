package com.example.messenger.domain.message

import kotlinx.coroutines.flow.Flow

interface MessageRepository {
    fun observe(chatId: Int): Flow<MessageThread?>
    fun enqueue(chatId: Int, message: Message)
    suspend fun retry(chatId: Int, id: String)
    suspend fun cancel(chatId: Int, id: String)
    suspend fun refresh(chatId: Int, title: String? = null): MessageError?
    suspend fun older(chatId: Int): MessageError?
    suspend fun search(chatId: Int, query: String): MessageError?
}