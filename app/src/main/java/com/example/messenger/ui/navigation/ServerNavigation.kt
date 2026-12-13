package com.example.messenger.ui.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.example.messenger.ui.screens.ServerSettingsScreen
import com.example.messenger.ui.server.ServerViewModel
import kotlinx.serialization.Serializable

@Serializable
data class ServerSettingsRoute(val serverId: Int) : NavKey

internal fun EntryProviderScope<NavKey>.serverSettingsEntry(
    viewModel: ServerViewModel,
    onBack: () -> Unit
) {
    entry<ServerSettingsRoute> { route ->
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        ServerSettingsScreen(
            server = state.servers.firstOrNull { it.id == route.serverId },
            onAction = viewModel::onAction,
            onBack = onBack
        )
    }
}
