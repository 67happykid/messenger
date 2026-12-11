package com.example.messenger.ui.navigation

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import com.example.messenger.data.settings.MainHeaderLayout
import com.example.messenger.ui.components.Navbar
import com.example.messenger.ui.components.MainTab
import com.example.messenger.ui.theme.AppTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.example.messenger.ui.screens.ErrorScreen
import com.example.messenger.ui.screens.LoadingScreen
import com.example.messenger.ui.screens.SettingsSection
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.messenger.ui.screens.MainScreen
import com.example.messenger.ui.server.ServerAction
import com.example.messenger.ui.server.ServerViewModel
import com.example.messenger.ui.screens.SettingsScreen
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.example.messenger.ui.screens.AccountScreen
import com.example.messenger.ui.theme.ThemeMod
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import com.example.messenger.ui.screens.AppearanceScreen
import com.example.messenger.data.user.DemoUserRepo
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.messenger.ui.settings.AccountViewModel
import androidx.compose.ui.platform.LocalContext
import com.example.messenger.data.settings.PrivacySettings
import com.example.messenger.ui.screens.PrivacyScreen
import com.example.messenger.data.settings.SoundChange
import com.example.messenger.data.settings.SoundSettings
import com.example.messenger.ui.screens.SoundScreen
import com.example.messenger.data.settings.NotificationOption
import com.example.messenger.data.settings.NotificationSettings
import com.example.messenger.ui.screens.NotificationsScreen
import com.example.messenger.ui.viewmodel.MainViewModel
import com.example.messenger.domain.ChatRepo

@Composable
fun AppNavigation(
    inviteToken: String?,
    headerLayout: MainHeaderLayout,
    onHeaderLayoutChange: (MainHeaderLayout) -> Unit,
    onSettingsSectionClick: (SettingsSection) -> Unit,
    onLogoutClick: () -> Unit,
    onPasswordClick: () -> Unit,
    themeMod: ThemeMod,
    onThemeModChange: (ThemeMod) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    userRepo: DemoUserRepo,
    chatRepo: ChatRepo,
    onChatReauthorize: () -> Unit,
    privacy: PrivacySettings,
    onShowOnlineStatusChange: (Boolean) -> Unit,
    onAllowFriendInvitesChange: (Boolean) -> Unit,
    sound: SoundSettings,
    onSoundChange: (SoundChange) -> Unit,
    notifications: NotificationSettings,
    onNotificationOptionChange: (NotificationOption, Boolean) -> Unit
) {
    val backStack = rememberNavBackStack(MainRoute)
    val serverViewModel: ServerViewModel = viewModel()
    val serverState by serverViewModel.uiState.collectAsStateWithLifecycle()
    var openServerId by rememberSaveable { mutableStateOf<Int?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(openServerId, serverState.servers) {
        val serverId = openServerId ?: return@LaunchedEffect
        if (serverState.servers.none { it.id == serverId }) {
            openServerId = null
        } else if (serverViewModel.uiState.value.selectedServerId != serverId) {
            serverViewModel.onAction(ServerAction.SelectServer(serverId))
        }
    }

    LaunchedEffect(serverState.notice) {
        val notice = serverState.notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        serverViewModel.onAction(ServerAction.NoticeShown)
    }

    val goBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)

        }
    }

    fun selectTab(tab: MainTab) {
        openServerId = null
        serverViewModel.onAction(ServerAction.CloseChannel)
        val route: NavKey = when (tab) {
            MainTab.HOME -> MainRoute
            MainTab.SETTINGS -> SettingsRoute
            MainTab.ACCOUNT -> AccountRoute
        }
        val targetSize = if (route == MainRoute) 1 else 2
        if (backStack.size == targetSize && backStack.lastOrNull() == route) return

        Snapshot.withMutableSnapshot {
            while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            if (route != MainRoute) backStack.add(route)
        }
    }

    val selectedTab = when (backStack.getOrNull(1)) {
        SettingsRoute -> MainTab.SETTINGS
        AccountRoute -> MainTab.ACCOUNT
        else -> MainTab.HOME
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            NavDisplay(
                modifier = Modifier.fillMaxSize(),
                backStack = backStack,
                onBack = goBack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),

                transitionSpec = {
                    slideInHorizontally(
                        initialOffsetX = { width -> width },
                        animationSpec = tween(
                            durationMillis = 350,
                            easing = FastOutSlowInEasing
                        )
                    ) togetherWith slideOutHorizontally(
                        targetOffsetX = { width -> -width / 4 },
                        animationSpec = tween(
                            durationMillis = 350,
                            easing = FastOutSlowInEasing
                        )
                    )
                },

                popTransitionSpec = {
                    slideInHorizontally(
                        initialOffsetX = { width -> -width / 4 },
                        animationSpec = tween(
                            durationMillis = 350,
                            easing = FastOutSlowInEasing
                        )
                    ) togetherWith slideOutHorizontally(
                        targetOffsetX = { width -> width },
                        animationSpec = tween(
                            durationMillis = 350,
                            easing = FastOutSlowInEasing
                        )
                    )
                },

                predictivePopTransitionSpec = { _ ->
                    slideInHorizontally(
                        initialOffsetX = { width -> -width / 4 },
                        animationSpec = tween(durationMillis = 350)
                    ) togetherWith slideOutHorizontally(
                        targetOffsetX = { width -> width },
                        animationSpec = tween(durationMillis = 350)
                    )
                },

                entryProvider = entryProvider {
                    entry<MainRoute> {
                        val context = LocalContext.current

                        val mainViewModel: MainViewModel = viewModel()

                        val mainState by mainViewModel.uiState
                            .collectAsStateWithLifecycle()

                        MainScreen(
                            inviteToken = inviteToken,
                            uiState = mainState,
                            onSearchQueryChange = mainViewModel::updateSearchQuery,
                            onOnlyFavoritesChange = mainViewModel::updateOnlyFavorites,
                            onRetryClick = mainViewModel::loadData,

                            serverState = serverState.copy(selectedServerId = openServerId),
                            serverMode = openServerId != null,
                            isActive = backStack.lastOrNull() == MainRoute,
                            onServerClick = { serverId ->
                                if (backStack.lastOrNull() == MainRoute && openServerId != serverId) {
                                    serverViewModel.onAction(ServerAction.SelectServer(serverId))
                                    openServerId = serverId
                                }
                            },
                            onServerAction = serverViewModel::onAction,
                            onServerSettingsClick = { serverId ->
                                if (backStack.lastOrNull() == MainRoute && openServerId == serverId) {
                                    backStack.add(ServerSettingsRoute(serverId))
                                }
                            },
                            onExitServer = {
                                serverViewModel.onAction(ServerAction.CloseChannel)
                                openServerId = null
                            },

                            headerLayout = headerLayout,
                            onHeaderLayoutChange = onHeaderLayoutChange,
                            onSettingsClick = { selectTab(MainTab.SETTINGS) },
                            onProfileClick = { selectTab(MainTab.ACCOUNT) },

                            onChatClick = { chatId ->
                                if (backStack.lastOrNull() == MainRoute) {
                                    backStack.add(PrivateChatRoute(chatId))
                                }
                            },

                            onCreateChatClick = {
                                Toast.makeText(
                                    context,
                                    "Создание чата пока не подключено",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },

                            onCreateChannelClick = {
                                Toast.makeText(
                                    context,
                                    "Создание канала пока не подключено",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }

                    serverSettingsEntry(
                        viewModel = serverViewModel,
                        onBack = {
                            if (serverViewModel.uiState.value.servers.none { it.id == openServerId }) {
                                openServerId = null
                            }
                            goBack()
                        }
                    )

                    entry<PrivateChatRoute> { route ->
                        PrivateChatNavigation(
                            inviteToken = null,
                            chatTitle = "User Name ${route.chatId}",
                            onChatBackClick = goBack
                        )
                    }

                    entry<SettingsRoute> {
                        SettingsScreen(
                            onBackClick = goBack,
                            onSectionClick = { section ->
                                when (section) {
                                    SettingsSection.ACCOUNT -> {
                                        if (backStack.lastOrNull() != AccountRoute) {
                                            backStack.add(AccountRoute)
                                        }
                                    }

                                    SettingsSection.APPEARANCE -> {
                                        if (backStack.lastOrNull() != AppearanceRoute) {
                                            backStack.add(AppearanceRoute)
                                        }
                                    }

                                    SettingsSection.PRIVACY -> {
                                        if (backStack.lastOrNull() != PrivacyRoute) {
                                            backStack.add(PrivacyRoute)
                                        }
                                    }

                                    SettingsSection.SOUND -> {
                                        if (backStack.lastOrNull() != SoundRoute) {
                                            backStack.add(SoundRoute)
                                        }
                                    }

                                    SettingsSection.NOTIFICATIONS -> {
                                        if (backStack.lastOrNull() != NotificationsRoute) {
                                            backStack.add(NotificationsRoute)
                                        }
                                    }

                                    else -> {
                                        onSettingsSectionClick(section)
                                    }
                                }
                            },
                            onLogoutClick = onLogoutClick
                        )
                    }

                    entry<AccountRoute> {
                        val accountViewModel: AccountViewModel = viewModel(
                            factory = AccountViewModel.factory(userRepo)
                        )

                        val accountState by accountViewModel.uiState
                            .collectAsStateWithLifecycle()

                        when {
                            accountState.isLoading -> {
                                LoadingScreen()
                            }

                            accountState.loadError != null -> {
                                ErrorScreen(
                                    onRetryClick = accountViewModel::loadProfile
                                )
                            }

                            else -> {
                                AccountScreen(
                                    state = accountState,
                                    onBackClick = goBack,

                                    onAction = { action ->
                                        when (action) {
                                            AccountAction.CHANGE_USERNAME -> {
                                                accountViewModel.openUsernameEditor()
                                            }

                                            AccountAction.CHANGE_EMAIL -> {
                                                accountViewModel.openEmailEditor()
                                            }

                                            AccountAction.CHANGE_PHONE -> {
                                                accountViewModel.openPhoneEditor()
                                            }

                                            else -> {
                                                onAccountAction(action)
                                            }
                                        }
                                    },

                                    onUsernameDraftChange =
                                        accountViewModel::changeUsernameDraft,
                                    onUsernameSave =
                                        accountViewModel::saveUsername,
                                    onUsernameDismiss =
                                        accountViewModel::dismissUsernameEditor,

                                    onEmailDraftChange =
                                        accountViewModel::changeEmailDraft,
                                    onEmailSave =
                                        accountViewModel::saveEmail,
                                    onEmailDismiss =
                                        accountViewModel::dismissEmailEditor,

                                    onPhoneDraftChange =
                                        accountViewModel::changePhoneDraft,
                                    onPhoneSave =
                                        accountViewModel::savePhone,
                                    onPhoneDismiss =
                                        accountViewModel::dismissPhoneEditor
                                )
                            }
                        }
                    }

                    entry<AppearanceRoute> {
                        AppearanceScreen(
                            themeMod = themeMod,
                            dynamicColor = dynamicColor,
                            onThemeModChange = onThemeModChange,
                            onDynamicColorChange = onDynamicColorChange,
                            onBackClick = goBack
                        )
                    }

                    entry<PrivacyRoute> {
                        PrivacyScreen(
                            settings = privacy,
                            onShowOnlineStatusChange = onShowOnlineStatusChange,
                            onAllowFriendInvitesChange = onAllowFriendInvitesChange,
                            onBackClick = goBack
                        )
                    }

                    entry<SoundRoute> {
                        SoundScreen(
                            settings = sound,
                            onSoundChange = onSoundChange,
                            onBackClick = goBack
                        )
                    }

                    entry<NotificationsRoute> {
                        NotificationsScreen(
                            settings = notifications,
                            onOptionChange = onNotificationOptionChange,
                            onBackClick = goBack
                        )
                    }
                }
            )
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }

        if (backStack.lastOrNull() != MainRoute) {
            Navbar(
                selectedTab = selectedTab,
                onTabClick = ::selectTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppTheme.colors.layoutBackground)
                    .navigationBarsPadding()
                    .height(56.dp)
            )
        }
    }
}