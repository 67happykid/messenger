package com.example.messenger.data.server

import android.content.Context
import com.example.messenger.domain.server.*
import com.example.messenger.ui.server.ServerViewModel

// В тестах управляем синхронизацией сами, без системной очереди.
private object TestScheduler : SyncScheduler {
    override fun schedulePeriodic() = Unit
    override suspend fun request() = false
    override suspend fun requestAfterEdit() = Unit
    override suspend fun cancel() = Unit
    override suspend fun reconcile() = Unit
}

internal fun manualViewModel(context: Context, repository: ServerRepository) =
    ServerViewModel(repository, TestScheduler, ServerSortPreferences(context), EditServerUseCase(repository))
