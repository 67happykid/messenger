package com.example.messenger.di

import android.content.Context
import com.example.messenger.background.ChatSyncScheduler
import com.example.messenger.data.chat.ChatLocalSource
import com.example.messenger.data.chat.NetworkChatRepo
import com.example.messenger.data.local.dao.SyncOperationDao
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.data.sync.ChatSyncRepo
import com.example.messenger.domain.ChatRepo
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.sync.Mutex
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ChatModule {

    @Provides
    @Singleton
    fun provideChatLoadingMutex(): Mutex = Mutex()

    @Provides
    @Singleton
    fun provideChatRepo(
        remote: RemoteChatDataSource,
        local: ChatLocalSource,
        clock: Clock,
        mutex: Mutex
    ): ChatRepo {
        return NetworkChatRepo(
            remote = remote,
            local = local,
            clock = clock,
            pageSize = 2,
            loadingMutex = mutex
        )
    }

    @Provides
    @Singleton
    fun provideChatSyncRepo(
        remote: RemoteChatDataSource,
        local: ChatLocalSource,
        clock: Clock,
        mutex: Mutex
    ): ChatSyncRepo {
        return ChatSyncRepo(
            remote = remote,
            local = local,
            clock = clock,
            loadingMutex = mutex,
            pageSize = 2
        )
    }

    @Provides
    @Singleton
    fun provideChatSyncScheduler(
        @ApplicationContext context: Context,
        operationDao: SyncOperationDao
    ): ChatSyncScheduler {
        return ChatSyncScheduler(
            context = context,
            operationDao = operationDao
        )
    }
}