package com.example.messenger.data.local

import com.example.messenger.data.local.dao.MessageDao
import javax.inject.Inject
import androidx.room.withTransaction
import com.example.messenger.data.chat.RemoteMessagePage
import com.example.messenger.data.local.entity.MessageNotice
import com.example.messenger.data.local.entity.MessageThreadEntity
import com.example.messenger.data.local.mapper.toDomain
import com.example.messenger.data.local.mapper.toEntity
import com.example.messenger.domain.message.MessageThread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MessageLocalDataSource @Inject constructor(
    private val database: MessengerDatabase,
    private val dao: MessageDao
) {

    fun observe(chatId: Int): Flow<MessageThread?> =
        dao.observe(chatId).map { it?.toDomain() }

    suspend fun thread(chatId: Int) = dao.thread(chatId) ?: MessageThreadEntity(chatId)

    suspend fun save(
        thread: MessageThreadEntity,
        page: RemoteMessagePage,
        replace: Boolean,
        search: Boolean,
        title: String?,
        previousSequence: Long
    ) = database.withTransaction {
        dao.ensureThread(thread)
        if (replace) dao.deleteSynced(thread.chatId)
        val visibleIds = if (search) dao.historyIds(thread.chatId).toSet() else emptySet()
        dao.upsertMessages(page.messages.map {
            it.toEntity(thread.chatId, inHistory = !search || it.message.id in visibleIds)
        })
        if (title != null) {
            val incoming = page.messages.filter { !it.message.isFromMe && it.sequence > previousSequence }
            dao.addNotices(incoming.map { MessageNotice(thread.chatId, it.message.id, title) })
        }
        dao.upsertThread(thread)
    }
}
