package com.example.messenger.di

import android.content.Context
import com.example.messenger.data.chat.ChatLocalSource
import com.example.messenger.data.local.MessengerDatabase
import com.example.messenger.data.local.RoomChatLocalSource
import com.example.messenger.data.local.openMessengerDatabase
import com.example.messenger.data.local.dao.ChatDao
import com.example.messenger.data.local.dao.MessageDao
import com.example.messenger.data.local.dao.SyncOperationDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): MessengerDatabase {
        return openMessengerDatabase(
            context = context,
            peerDemo = NetworkModule.DEMO_TOKEN == "demo-peer-token"
        )
    }

    @Provides
    fun provideChatDao(
        database: MessengerDatabase
    ): ChatDao = database.chatDao()

    @Provides
    fun provideMessageDao(
        database: MessengerDatabase
    ): MessageDao = database.messageDao()

    @Provides
    fun provideSyncOperationDao(
        database: MessengerDatabase
    ): SyncOperationDao = database.syncOperationDao()

    @Provides
    @Singleton
    fun provideLocalChatSource(
        chatDao: ChatDao
    ): ChatLocalSource {
        return RoomChatLocalSource(chatDao)
    }
}