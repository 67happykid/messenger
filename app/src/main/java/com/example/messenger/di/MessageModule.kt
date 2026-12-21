package com.example.messenger.di

import android.content.Context
import com.example.messenger.background.MessageNotifications
import com.example.messenger.background.MessageSyncScheduler
import com.example.messenger.data.chat.MessageLocks
import com.example.messenger.data.chat.NetworkMessageRepo
import com.example.messenger.data.chat.OfflineMessageRepo
import com.example.messenger.data.network.ChatApi
import com.example.messenger.data.network.DemoSession
import com.example.messenger.data.network.MessageRemoteDataSource
import com.example.messenger.data.network.RemoteChatDataSource
import com.example.messenger.data.settings.SettingsRepo
import com.example.messenger.domain.message.MessageRepository
import com.example.messenger.domain.message.MessageSession
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MessageScope

class ActiveMessageSession @Inject constructor(
    private val demo: DemoSession,
    private val notifications: MessageNotifications
) : MessageSession {
    override fun reauthorize() = demo.reauthorize()
    override fun setVisible(chatId: Int, visible: Boolean) = notifications.setVisible(chatId, visible)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MessageModule {
    @Binds
    abstract fun repository(repo: OfflineMessageRepo): MessageRepository

    @Binds
    abstract fun session(session: ActiveMessageSession): MessageSession

    @Binds
    abstract fun remote(repo: NetworkMessageRepo): MessageRemoteDataSource

    companion object {
        @Provides
        @Singleton
        @MessageScope
        fun provideMessageScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Provides
        @Singleton
        fun provideLocks(): MessageLocks = MessageLocks()

        @Provides
        @Singleton
        fun provideScheduler(@ApplicationContext context: Context): MessageSyncScheduler =
            MessageSyncScheduler(context, if (NetworkModule.DEMO_TOKEN == "demo-peer-token") "peer" else "main")

        @Provides
        @Singleton
        fun provideSettings(@ApplicationContext context: Context): SettingsRepo = SettingsRepo(context)

        @Provides
        @Singleton
        fun provideNetworkMessageRepo(
            chatApi: ChatApi,
            remote: RemoteChatDataSource,
            @MessageScope scope: CoroutineScope
        ): NetworkMessageRepo = NetworkMessageRepo(chatApi, remote, scope, startMemoryOutbox = false)
    }
}
