package com.example.messenger.domain.usecase.message

import javax.inject.Inject
import com.example.messenger.domain.message.MessageError
import com.example.messenger.domain.message.MessageRepository
import java.time.Clock
import kotlinx.coroutines.flow.first

class RefreshMessagesUseCase @Inject constructor(
    private val repository: MessageRepository,
    private val clock: Clock
) {
    suspend fun needsRefresh(chatId: Int): Boolean {
        val lastSync = repository.observe(chatId).first()?.lastSyncMillis ?: return true
        return clock.millis() - lastSync >= CACHE_TTL_MS
    }

    suspend operator fun invoke(chatId: Int): MessageError? = repository.refresh(chatId)

    companion object {
        const val CACHE_TTL_MS = 60_000L
    }
}