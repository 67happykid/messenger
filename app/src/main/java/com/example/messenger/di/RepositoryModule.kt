package com.example.messenger.di

import com.example.messenger.data.chat.DemoFavoriteChatsRepo
import com.example.messenger.domain.FavoriteChatsRepo
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindFavoriteChatsRepo(
        implementation: DemoFavoriteChatsRepo
    ): FavoriteChatsRepo
}