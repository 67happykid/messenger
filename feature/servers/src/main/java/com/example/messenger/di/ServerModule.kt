package com.example.messenger.di

import android.content.Context
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import com.example.messenger.data.server.*
import com.example.messenger.domain.server.ServerRepository
import com.example.messenger.domain.server.SortPreferences
import com.example.messenger.domain.server.SyncScheduler
import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.http.Url
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ServerBindings {
    @Binds abstract fun repository(impl: ServerRepositoryImpl): ServerRepository
    @Binds abstract fun scheduler(impl: ServerSync): SyncScheduler
    @Binds abstract fun preferences(impl: ServerSortPreferences): SortPreferences
    @Binds abstract fun workers(impl: ServerWorkerFactory): WorkerFactory
}

@Module
@InstallIn(SingletonComponent::class)
internal object ServerModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context) = ServerDatabase.open(context)

    @Provides fun dao(db: ServerDatabase): ServerDao = db.servers()
    @Provides fun clock(): Clock = Clock.systemUTC()
    @Provides fun url() = Url("http://127.0.0.1:8080/api/")

    @Provides @Singleton
    fun client(url: Url): HttpClient = createServerHttpClient(url, { DEMO_SERVER_TOKEN })

    // Повторные попытки выполняет WorkManager.
    @Provides fun remote(client: HttpClient, url: Url, clock: Clock) =
        RemoteServerDataSource(client, url, clock, retryHttp = false)

    @Provides fun workManager(@ApplicationContext context: Context) = WorkManager.getInstance(context)
}
