package com.example.messenger.search

import com.example.messenger.domain.message.Message
import com.example.messenger.domain.message.MessageError
import com.example.messenger.domain.message.MessageRepository
import com.example.messenger.domain.message.MessageSession
import com.example.messenger.domain.message.MessageThread
import com.example.messenger.domain.usecase.message.ObserveMessagesUseCase
import com.example.messenger.domain.usecase.message.RefreshMessagesUseCase
import com.example.messenger.domain.usecase.message.SearchMessagesUseCase
import com.example.messenger.domain.usecase.message.SendMessageUseCase
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow

internal class SearchFixture {
    val clock = Clock.fixed(Instant.parse("2035-01-01T00:00:00Z"), ZoneOffset.UTC)
    val cached = Message(id = "local", text = "План на завтра", timestamp = 20)
    val other = Message(id = "other", text = "Купить билеты", timestamp = 30)
    val remote = Message(id = "old", text = "План встречи", timestamp = 10, inHistory = false)
    val thread = MutableStateFlow(MessageThread(listOf(cached, other), clock.millis(), false))
    val requests = mutableListOf<Pair<Int, String>>()
    var answer: suspend () -> MessageError? = { null }

    fun addRemoteMatch() {
        thread.value = thread.value.copy(messages = listOf(cached, other, remote))
    }

    val repository: MessageRepository = object : MessageRepository {
        override fun observe(chatId: Int) = thread

        override suspend fun search(chatId: Int, query: String): MessageError? {
            requests.add(chatId to query)
            return answer()
        }

        override suspend fun refresh(chatId: Int, title: String?): MessageError? = null
        override suspend fun older(chatId: Int) = error("Неожиданная пагинация")
        override fun enqueue(chatId: Int, message: Message) = error("Неожиданная отправка")
        override suspend fun retry(chatId: Int, id: String) = error("Неожиданная повторная отправка")
        override suspend fun cancel(chatId: Int, id: String) = error("Неожиданная отмена")
    }

    fun viewModel() = PrivateMessagesViewModel(
        7,
        repository,
        ObserveMessagesUseCase(repository),
        RefreshMessagesUseCase(repository, clock),
        SearchMessagesUseCase(repository),
        SendMessageUseCase(repository, clock),
        object : MessageSession {
            override fun reauthorize() = error("Неожиданная авторизация")
            override fun setVisible(chatId: Int, visible: Boolean) = Unit
        }
    )
}
