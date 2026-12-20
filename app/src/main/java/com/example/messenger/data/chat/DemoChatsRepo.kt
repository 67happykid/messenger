package com.example.messenger.data.chat

import com.example.messenger.domain.ChatSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class DemoChatsRepo {

    private val chats = listOf(
        ChatSummary(
            id = 1,
            title = "Иван",
            lastMessage = "Ты на лекции? Го во ВкусВилл"
        ),
        ChatSummary(
            id = 2,
            title = "Некит",
            lastMessage = "Разбуди пж часов в 9-10"
        ),
        ChatSummary(
            id = 3,
            title = "Кирилл Елисеев",
            lastMessage = "Йоу, Димасик у тебя?"
        ),
        ChatSummary(
            id = 4,
            title = "Андрей",
            lastMessage = "Го в компы после лекции"
        ),
        ChatSummary(
            id = 5,
            title = "Чат с одногруппниками",
            lastMessage = "..."
        ),
        ChatSummary(
            id = 6,
            title = "Димас",
            lastMessage = "Ну так шо, мне подниматься?"
        ),
        ChatSummary(
            id = 7,
            title = "Серёга",
            lastMessage = "Можешь распечатать?"
        ),
        ChatSummary(
            id = 8,
            title = "Чат квартиры",
            lastMessage = "К нам коменда заходила"
        )
    )

    suspend fun loadChats(): List<ChatSummary> {
        delay(600)
        return chats
    }

    suspend fun searchChats(
        chats: List<ChatSummary>,
        query: String,
        onlyFavorites: Boolean,
        favoriteChatIds: Set<Int>
    ): List<ChatSummary> = withContext(Dispatchers.Default) {
        chats.filter { chat ->
            currentCoroutineContext().ensureActive()

            val matchesQuery = chat.title.contains(
                other = query,
                ignoreCase = true
            )

            val matchesFavorites =
                !onlyFavorites || chat.id in favoriteChatIds

            matchesQuery && matchesFavorites
        }
    }
}