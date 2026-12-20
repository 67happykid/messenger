package com.example.messenger.domain.usecase

import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.FavoriteChatsRepo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

class ObserveChatSearchParamsUseCase @Inject constructor(
    private val favoriteChatsRepo: FavoriteChatsRepo
) {
    operator fun invoke(
        query: Flow<String>,
        onlyFavorites: Flow<Boolean>
    ): Flow<ChatSearchParams> = flow {

        val favoriteIds = favoriteChatsRepo.loadFavoriteChatIds()

        emitAll(
            combine(query, onlyFavorites) { text, favorites ->
                ChatSearchParams(
                    query = text,
                    favoriteIds = if (favorites) favoriteIds else null
                )
            }.distinctUntilChanged()
        )
    }
}