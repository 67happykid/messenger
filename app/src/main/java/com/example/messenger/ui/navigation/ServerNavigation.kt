package com.example.messenger.ui.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.example.messenger.ui.screens.LoadingScreen
import com.example.messenger.ui.screens.ServerScreen
import com.example.messenger.ui.screens.ServerSettingsScreen
import com.example.messenger.ui.server.ServerAction
import com.example.messenger.ui.server.ServerViewModel
import kotlinx.serialization.Serializable

@Serializable
data class ServerRoute(val serverId: Int) : NavKey

@Serializable
data class ServerSettingsRoute(val serverId: Int) : NavKey

internal fun EntryProviderScope<NavKey>.serverEntries(
    viewModel: ServerViewModel,
    onSelectServer: (currentId: Int, selectedId: Int) -> Unit,
    onOpenSettings: (Int) -> Unit,
    onMissingServer: (Int) -> Unit,
    onBack: () -> Unit,
    onProfileClick: () -> Unit
) {
    entry<ServerRoute> { route ->
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val serverExists = state.servers.any { it.id == route.serverId }

        LaunchedEffect(route.serverId, serverExists) {
            if (!serverExists) {
                onMissingServer(route.serverId)
            } else if (viewModel.uiState.value.selectedServerId != route.serverId) {
                viewModel.onAction(ServerAction.SelectServer(route.serverId))
            }
        }

        if (serverExists && state.selectedServerId == route.serverId) {
            ServerScreen(
                state = state,
                onAction = { action ->
                    if (action is ServerAction.SelectServer) {
                        onSelectServer(route.serverId, action.id)
                    } else {
                        viewModel.onAction(action)
                    }
                },
                onSettingsClick = onOpenSettings,
                onProfileClick = onProfileClick
            )
        } else {
            LoadingScreen()
        }
    }

    entry<ServerSettingsRoute> { route ->
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        ServerSettingsScreen(
            server = state.servers.firstOrNull { it.id == route.serverId },
            onAction = viewModel::onAction,
            onBack = onBack
        )
    }
}
