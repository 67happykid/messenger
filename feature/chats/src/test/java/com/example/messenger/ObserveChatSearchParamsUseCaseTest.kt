package com.example.messenger

import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.FavoriteChatsRepo
import com.example.messenger.domain.usecase.ObserveChatSearchParamsUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveChatSearchParamsUseCaseTest {

    private class FakeFavoriteChatsRepo(
        private val ids: Set<Int>
    ) : FavoriteChatsRepo {

        var callCount = 0
            private set

        override suspend fun loadFavoriteChatIds(): Set<Int> {
            callCount++
            return ids
        }
    }

    @Test
    fun favoritesDisabledReturnsNullFilter() = runTest {
        val repository = FakeFavoriteChatsRepo(setOf(1, 2, 6))

        val useCase = ObserveChatSearchParamsUseCase(repository)

        val result = useCase(
            query = flowOf("иван"),
            onlyFavorites = flowOf(false)
        ).first()

        assertEquals("иван", result.query)
        assertNull(result.favoriteIds)
    }

    @Test
    fun favoritesEnabledReturnsFavoriteIds() = runTest {
        val repository = FakeFavoriteChatsRepo(setOf(1, 2, 6))

        val useCase = ObserveChatSearchParamsUseCase(repository)

        val result = useCase(
            query = flowOf("иван"),
            onlyFavorites = flowOf(true)
        ).first()

        assertEquals("иван", result.query)
        assertEquals(setOf(1, 2, 6), result.favoriteIds)
    }

    @Test
    fun emptyFavoritesReturnsEmptySet() = runTest {
        val repository = FakeFavoriteChatsRepo(emptySet())

        val useCase = ObserveChatSearchParamsUseCase(repository)

        val result = useCase(
            query = flowOf(""),
            onlyFavorites = flowOf(true)
        ).first()

        assertEquals("", result.query)
        assertEquals(emptySet<Int>(), result.favoriteIds)
    }

    @Test
    fun changingSearchQueryUpdatesParameters() = runTest {
        val repository = FakeFavoriteChatsRepo(setOf(1, 2))

        val useCase = ObserveChatSearchParamsUseCase(repository)

        val query = MutableStateFlow("")
        val favorites = MutableStateFlow(true)

        val results = mutableListOf<ChatSearchParams>()

        val job = backgroundScope.launch {
            useCase(query, favorites).toList(results)
        }

        runCurrent()

        query.value = "иван"

        runCurrent()

        assertEquals(2, results.size)
        assertEquals("", results[0].query)
        assertEquals("иван", results[1].query)
        assertEquals(setOf(1, 2), results[1].favoriteIds)

        job.cancel()
    }

    @Test
    fun switchingFavoritesUpdatesFilterWithoutReloadingIds() =
        runTest {
            val repository = FakeFavoriteChatsRepo(setOf(1, 6))

            val useCase = ObserveChatSearchParamsUseCase(repository)

            val query = MutableStateFlow("чат")
            val favorites = MutableStateFlow(false)

            val results = mutableListOf<ChatSearchParams>()

            val job = backgroundScope.launch {
                useCase(query, favorites).toList(results)
            }

            runCurrent()

            favorites.value = true
            runCurrent()

            favorites.value = false
            runCurrent()

            assertEquals(3, results.size)
            assertNull(results[0].favoriteIds)
            assertEquals(setOf(1, 6), results[1].favoriteIds)
            assertNull(results[2].favoriteIds)

            assertEquals(1, repository.callCount)

            job.cancel()
        }
}