package com.example.messenger.domain

interface FavoriteChatsRepo {
    suspend fun loadFavoriteChatIds(): Set<Int>
}