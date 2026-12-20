package com.example.messenger.data.chat

import com.example.messenger.domain.FavoriteChatsRepo
import kotlinx.coroutines.delay
import javax.inject.Inject

class DemoFavoriteChatsRepo @Inject constructor() : FavoriteChatsRepo {

    private val favoriteChatIds = setOf(1, 2, 6)

    override suspend fun loadFavoriteChatIds(): Set<Int> {
        delay(400)
        return favoriteChatIds
    }
}