package com.example.messenger.di

import android.content.Context
import android.content.pm.ApplicationInfo
import com.example.messenger.data.network.ChatApi
import com.example.messenger.data.network.MemoryTokenProvider
import com.example.messenger.data.network.NetworkClient
import com.example.messenger.data.network.RemoteChatDataSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    const val DEMO_TOKEN = "demo-token"
    // Для второго аккаунта
    //const val DEMO_TOKEN = "demo-peer-token"

    @Provides
    @Singleton
    fun provideTokenProvider(): MemoryTokenProvider {
        return MemoryTokenProvider(
            initialToken = DEMO_TOKEN
        )
    }

    @Provides
    @Singleton
    fun provideChatApi(
        @ApplicationContext context: Context,
        tokens: MemoryTokenProvider
    ): ChatApi {
        return NetworkClient.createChatApi(
            baseUrl = "http://localhost:8080/api/",
            tokenProvider = tokens,
            enableLogging = (
                    context.applicationInfo.flags and
                            ApplicationInfo.FLAG_DEBUGGABLE
                    ) != 0
        )
    }

    @Provides
    @Singleton
    fun provideRemoteChatSource(
        api: ChatApi
    ): RemoteChatDataSource {
        return RemoteChatDataSource(api = api)
    }
}