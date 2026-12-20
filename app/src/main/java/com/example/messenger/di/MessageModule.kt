package com.example.messenger.di

import com.example.messenger.data.chat.NetworkMessageRepo
import com.example.messenger.data.chat.OfflineMessageRepo
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.network.ChatApi
import com.example.messenger.data.network.RemoteChatDataSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MessageModule {

    @Provides
    @Singleton
    fun provideMessageScope(): CoroutineScope {
        return CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        )
    }

    @Provides
    @Singleton
    fun provideNetworkMessageRepo(
        chatApi: ChatApi,
        remote: RemoteChatDataSource,
        scope: CoroutineScope
    ): NetworkMessageRepo {
        return NetworkMessageRepo(
            chatApi,
            remote,
            scope,
            startMemoryOutbox = false
        )
    }

    @Provides
    @Singleton
    fun provideOfflineMessageRepo(
        database: MessengerDatabase,
        remote: NetworkMessageRepo,
        scope: CoroutineScope
    ): OfflineMessageRepo {
        return OfflineMessageRepo(
            database,
            remote,
            scope
        )
    }
}