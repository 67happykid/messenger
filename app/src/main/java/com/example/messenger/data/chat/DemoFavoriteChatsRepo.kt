package com.example.messenger.data.chat

import kotlinx.coroutines.delay

class DemoFavoriteChatsRepo {

    private val favoriteChatIds = setOf(1, 2, 6)

    suspend fun loadFavoriteChatIds(): Set<Int> {
        delay(400)
        return favoriteChatIds
    }
}