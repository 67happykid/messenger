package com.example.messenger.data.chat

import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import com.example.messenger.domain.ChatRepo
import java.time.Clock
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NetworkChatRepo(
    private val remote: RemoteChatDataSource,
    private val local: ChatLocalSource,
    private val clock: Clock = Clock.systemUTC(),
    private val pageSize: Int = 20,
    private val loadingMutex: Mutex = Mutex()
) : ChatRepo {

    init {
        require(pageSize in 1..50)
    }

    override fun observe(
        params: ChatSearchParams
    ): Flow<ChatSnapshot?> {
        return local.observe(params.normalized())
    }

    override suspend fun refresh(
        params: ChatSearchParams
    ): LoadResult<Unit> = loadingMutex.withLock {
        val normalizedParams = params.normalized()

        val result = remote.search(
            query = normalizedParams.query,
            favoriteIds = normalizedParams.favoriteIds,
            cursor = null,
            limit = pageSize
        )

        currentCoroutineContext().ensureActive()

        when (result) {
            is LoadResult.Success -> {
                local.save(
                    params = normalizedParams,
                    snapshot = ChatSnapshot(
                        items = result.value.items.toList(),
                        nextCursor = result.value.nextCursor,
                        lastRefreshAtMillis = clock.millis()
                    )
                )

                LoadResult.Success(Unit)
            }

            is LoadResult.Failure -> result
        }
    }

    override suspend fun loadNext(
        params: ChatSearchParams
    ): LoadResult<Unit> = loadingMutex.withLock {
        val normalizedParams = params.normalized()

        val current = local.read(normalizedParams)
            ?: return@withLock LoadResult.Success(Unit)

        val cursor = current.nextCursor
            ?: return@withLock LoadResult.Success(Unit)

        val result = remote.search(
            query = normalizedParams.query,
            favoriteIds = normalizedParams.favoriteIds,
            cursor = cursor,
            limit = pageSize
        )

        currentCoroutineContext().ensureActive()

        when (result) {
            is LoadResult.Success -> {
                val page = result.value

                if (page.nextCursor == cursor) {
                    return@withLock LoadResult.Failure(
                        NetworkError.InvalidData
                    )
                }

                val mergedItems = (current.items + page.items)
                    .associateBy { chat -> chat.id }
                    .values
                    .toList()

                local.save(
                    params = normalizedParams,
                    snapshot = current.copy(
                        items = mergedItems,
                        nextCursor = page.nextCursor
                    )
                )

                LoadResult.Success(Unit)
            }

            is LoadResult.Failure -> result
        }
    }

    private fun ChatSearchParams.normalized(): ChatSearchParams {
        return copy(
            query = query.trim().lowercase(Locale.ROOT),
            favoriteIds = favoriteIds?.toSortedSet()
        )
    }
}