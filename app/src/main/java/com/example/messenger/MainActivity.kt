package com.example.messenger

import android.Manifest
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.messenger.background.CHAT_ID
import com.example.messenger.background.OPEN_CHAT
import com.example.messenger.background.PROFILE
import com.example.messenger.background.MessageSyncScheduler
import com.example.messenger.data.sync.MessageSyncCoordinator
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.messenger.ui.theme.MessengerTheme
import androidx.compose.runtime.getValue
import com.example.messenger.ui.screens.LoadingScreen
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.messenger.ui.navigation.AppNavigation
import com.example.messenger.ui.theme.ThemeMod
import com.example.messenger.data.settings.SettingsRepo
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.messenger.ui.settings.AppSettingsViewModel
import com.example.messenger.data.user.DemoUserRepo
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.example.messenger.background.ChatSyncScheduler
import com.example.messenger.data.network.DemoSession
import com.example.messenger.domain.ChatRepo
import android.content.pm.PackageManager

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var chatRepo: ChatRepo

    @Inject
    lateinit var chatSyncScheduler: ChatSyncScheduler

    @Inject
    lateinit var demoSession: DemoSession

    @Inject lateinit var messageSync: MessageSyncCoordinator
    @Inject lateinit var messageScheduler: MessageSyncScheduler
    @Inject lateinit var settingsRepo: SettingsRepo

    private var notificationChatId by mutableStateOf<Int?>(null)
    private val requestNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Toast.makeText(
            this,
            if (granted) "Уведомления разрешены"
            else "Уведомления отключены",
            Toast.LENGTH_SHORT
        ).show()
    }

    private var inviteToken by mutableStateOf<String?>(null)

    private val userRepo by lazy {
        DemoUserRepo(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        handleIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                messageSync.pollOtherChats()
            }
        }

        setContent {
            val settingsViewModel: AppSettingsViewModel = viewModel(
                factory = AppSettingsViewModel.factory(settingsRepo)
            )

            val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.errorMessage) {
                val message = uiState.errorMessage

                if (message != null) {
                    Toast.makeText(
                        this@MainActivity,
                        message,
                        Toast.LENGTH_SHORT
                    ).show()

                    settingsViewModel.onErrorShown()
                }
            }

            val settings = uiState.settings

            if (settings == null) {
                MessengerTheme {
                    LoadingScreen()
                }

                return@setContent
            }

            val systemDarkTheme = isSystemInDarkTheme()

            val useDarkTheme = when (settings.themeMod) {
                ThemeMod.SYSTEM -> systemDarkTheme
                ThemeMod.LIGHT -> false
                ThemeMod.DARK -> true
            }

            MessengerTheme(
                darkTheme = useDarkTheme,
                dynamicColor = settings.dynamicColor
            ) {
                AppNavigation(
                    inviteToken = inviteToken,
                    notificationChatId = notificationChatId,
                    onNotificationHandled = { notificationChatId = null },
                    headerLayout = settings.mainHeaderLayout,
                    onHeaderLayoutChange = settingsViewModel::setMainHeaderLayout,

                    themeMod = settings.themeMod,
                    onThemeModChange = settingsViewModel::setThemeMod,

                    dynamicColor = settings.dynamicColor,
                    onDynamicColorChange = settingsViewModel::setDynamicColor,

                    userRepo = userRepo,
                    chatRepo = chatRepo,
                    chatSyncScheduler = chatSyncScheduler,
                    onChatReauthorize = demoSession::reauthorize,

                    privacy = settings.privacy,
                    onShowOnlineStatusChange = settingsViewModel::setShowOnlineStatus,
                    onAllowFriendInvitesChange = settingsViewModel::setAllowFriendInvites,

                    sound = settings.sound,
                    onSoundChange = settingsViewModel::updateSound,

                    notifications = settings.notifications,
                    onNotificationOptionChange = settingsViewModel::setNotificationOption,

                    onSettingsSectionClick = { section ->
                        Toast.makeText(
                            this@MainActivity,
                            "Раздел «${section.title}» пока не подключён",
                            Toast.LENGTH_SHORT
                        ).show()
                    },

                    onLogoutClick = {
                        Toast.makeText(
                            this@MainActivity,
                            "Выход из аккаунта пока не подключён",
                            Toast.LENGTH_SHORT
                        ).show()
                    },

                    onPasswordClick = {
                        Toast.makeText(
                            this@MainActivity,
                            "Изменение пароля пока не подключено",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == OPEN_CHAT &&
            intent.getStringExtra(PROFILE) == messageScheduler.profile
        ) {
            notificationChatId = intent.getIntExtra(CHAT_ID, -1).takeIf { it > 0 }
            intent.removeExtra(CHAT_ID)
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null && data.scheme == "messenger" && data.host == "invite") {
                inviteToken = data.getQueryParameter("token")
            }
        }
    }
}