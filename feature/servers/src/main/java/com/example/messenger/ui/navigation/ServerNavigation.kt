package com.example.messenger.ui.navigation

import android.Manifest
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.compose.LifecycleResumeEffect
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.messenger.ui.screens.ServerScreen
import com.example.messenger.ui.screens.ServerSettingsScreen
import com.example.messenger.ui.server.ServerAction
import com.example.messenger.ui.server.ServerViewModel
import kotlinx.serialization.Serializable

@Serializable
data object ServersRoute : NavKey

@Serializable
data class ServerSettingsRoute(val serverId: Int) : NavKey

@Composable
fun ServerNavigation(
    inviteToken: String?,
    onAppSettingsClick: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: ServerViewModel = hiltViewModel()
    val activity = LocalActivity.current
    val localNetwork = Manifest.permission.ACCESS_LOCAL_NETWORK
    fun hasLocalNetworkAccess(): Boolean = Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(context, localNetwork) == PackageManager.PERMISSION_GRANTED

    var canUseNetwork by remember { mutableStateOf(hasLocalNetworkAccess()) }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    val requestNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canUseNetwork = granted
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canUseNetwork = hasLocalNetworkAccess()
    }
    ObserveServerNetwork(canUseNetwork, viewModel)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(canUseNetwork) {
        if (canUseNetwork && Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifications = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun requestLocalNetworkAccess() {
        if (permissionRequested && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, localNetwork)
        ) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts(
                "package", context.packageName, null
            )))
            return
        }
        permissionRequested = true
        requestNetwork.launch(localNetwork)
    }
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(ServersRoute)
    val snackbarHostState = remember { SnackbarHostState() }

    fun goBack() {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    LaunchedEffect(state.notice) {
        val message = state.notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.onAction(ServerAction.NoticeShown)
    }

    Box {
        NavDisplay(
            backStack = backStack,
            onBack = ::goBack,
            entryProvider = entryProvider {
                entry<ServersRoute> {
                    LaunchedEffect(canUseNetwork) { viewModel.opened(canUseNetwork) }
                    val serverListState by viewModel.serverListState.collectAsStateWithLifecycle()
                    val query by viewModel.query.collectAsStateWithLifecycle()
                    val sortByName by viewModel.sortByName.collectAsStateWithLifecycle()

                    ServerScreen(
                        state = state,
                        serverListState = serverListState,
                        sync = sync,
                        query = query,
                        sortByName = sortByName,
                        onQueryChange = viewModel::setQuery,
                        onSortByNameChange = viewModel::setSortByName,
                        onRetryLoading = {
                            if (canUseNetwork) viewModel.retryLoading() else requestLocalNetworkAccess()
                        },
                        onCancelSync = viewModel::cancelSync,
                        onLoadMore = viewModel::loadMore,
                        inviteToken = inviteToken,
                        onAction = viewModel::onAction,
                        onSettingsClick = { backStack.add(ServerSettingsRoute(it)) },
                        onAppSettingsClick = onAppSettingsClick
                    )
                }

                entry<ServerSettingsRoute> { route ->
                    val server = state.servers.firstOrNull {
                        it.id == route.serverId
                    }

                    ServerSettingsScreen(
                        server = server,
                        onEdit = viewModel::onEdit,
                        onBack = ::goBack
                    )
                }
            }
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
        )
    }
}

@Composable
internal fun ObserveServerNetwork(allowed: Boolean, viewModel: ServerViewModel) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    LifecycleResumeEffect(manager, allowed, viewModel) {
        var listening = true
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (listening) viewModel.checkNetwork(allowed, true)
            }

            override fun onLost(network: Network) {
                if (listening) viewModel.checkNetwork(allowed, false)
            }
        }
        manager.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        // Пока экран был в фоне, сеть могла измениться без события для интерфейса.
        viewModel.checkNetwork(allowed, manager.activeNetwork != null)
        onPauseOrDispose {
            listening = false
            manager.unregisterNetworkCallback(callback)
        }
    }
}
