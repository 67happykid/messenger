package com.example.messenger.data.sync

import com.example.messenger.data.chat.ChatLocalSource
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.domain.ChatSearchParams
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.ChatSummary
import com.example.messenger.domain.LoadResult
import com.example.messenger.domain.NetworkError
import java.time.Clock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ChatSyncRepo(
    private val remote: RemoteChatDataSource,
    private val local: ChatLocalSource,
    private val loadingMutex: Mutex,
    private val clock: Clock = Clock.systemUTC(),
    private val pageSize: Int = 50,
    private val maxPages: Int = 100,
    private val maxChats: Int = 5_000
) {

    init {
        require(pageSize in 1..50)
        require(maxPages > 0)
        require(maxChats > 0)
    }

    suspend fun synchronize(
        onProgress: suspend (
            pagesLoaded: Int,
            chatsLoaded: Int
        ) -> Unit
    ): LoadResult<Int> = loadingMutex.withLock {

        val params = ChatSearchParams()
        val chats = linkedMapOf<Int, ChatSummary>()
        val seenCursors = mutableSetOf<String>()

        var cursor: String? = null

        onProgress(0, 0)

        repeat(maxPages) { pageIndex ->
            currentCoroutineContext().ensureActive()

            val result = remote.search(
                query = params.query,
                favoriteIds = params.favoriteIds,
                cursor = cursor,
                limit = pageSize
            )

            currentCoroutineContext().ensureActive()

            when (result) {
                is LoadResult.Failure -> {
                    return@withLock result
                }

                is LoadResult.Success -> {
                    val page = result.value

                    val nextCursor = page.nextCursor

                    if (
                        nextCursor != null &&
                        !seenCursors.add(nextCursor)
                    ) {
                        return@withLock LoadResult.Failure(
                            NetworkError.InvalidData
                        )
                    }

                    for (chat in page.items) {
                        if (chats.containsKey(chat.id)) {
                            return@withLock LoadResult.Failure(
                                NetworkError.InvalidData
                            )
                        }

                        chats[chat.id] = chat
                    }

                    if (chats.size > maxChats) {
                        return@withLock LoadResult.Failure(
                            NetworkError.InvalidData
                        )
                    }

                    onProgress(
                        pageIndex + 1,
                        chats.size
                    )

                    if (nextCursor == null) {
                        currentCoroutineContext().ensureActive()

                        local.save(
                            params = params,
                            snapshot = ChatSnapshot(
                                items = chats.values.toList(),
                                nextCursor = null,
                                lastRefreshAtMillis = clock.millis()
                            )
                        )

                        return@withLock LoadResult.Success(
                            chats.size
                        )
                    }

                    cursor = nextCursor
                }
            }
        }

        LoadResult.Failure(NetworkError.InvalidData)
    }
}