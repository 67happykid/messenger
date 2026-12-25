package com.example.messenger.ui.navigation

import com.example.messenger.ui.screens.MessageColors
import com.example.messenger.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel
import com.example.messenger.ui.screens.CallScreen
import com.example.messenger.ui.screens.PrivateMessagesScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

enum class Screen {
    MessageScreen,
    VoiceScreen
}

@Composable
fun PrivateChatNavigation(
    inviteToken: String?,
    chatId: Int,
    chatTitle: String,
    onChatBackClick: () -> Unit
) {
    val messagesViewModel =
        hiltViewModel<
                PrivateMessagesViewModel,
                PrivateMessagesViewModel.Factory>(
            key = "private-chat-$chatId",
            creationCallback = { factory ->
                factory.create(chatId)
            }
        )
    val startScreen = if (inviteToken != null && inviteToken.take(4) == "call")
        Screen.VoiceScreen
    else Screen.MessageScreen
    var currentScreen by rememberSaveable { mutableStateOf(startScreen) }

    BackHandler(enabled = currentScreen == Screen.VoiceScreen) {
        currentScreen = Screen.MessageScreen
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
//            (slideInHorizontally { width -> width } + fadeIn()).togetherWith(
//                slideOutHorizontally { width -> -width } + fadeOut()
//            )

            (slideInVertically { height -> height } + fadeIn()).togetherWith(
                slideOutVertically { height -> height } + fadeOut()
            )
        },
        label = "ScreenSwitchAnimation"
    ) { targetScreen ->
        when (targetScreen) {
            Screen.MessageScreen -> PrivateMessagesScreen(
                colors = AppTheme.colors.let {
                    MessageColors(
                        it.mainBackground, it.layoutBackground, it.textColor,
                        it.foundMessBackground, it.messageBackground, it.searchField
                    )
                },
                viewModel = messagesViewModel,
                chatTitle = chatTitle,
                onBackClick = onChatBackClick,
                onCallClick = { currentScreen = Screen.VoiceScreen },
                onVideocallClick = { currentScreen = Screen.VoiceScreen }
            )
            Screen.VoiceScreen -> CallScreen(
                onBackClick = { currentScreen = Screen.MessageScreen },
                onCallOffClick = { currentScreen = Screen.MessageScreen }
            )
        }
    }
}
