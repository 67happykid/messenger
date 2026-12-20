package com.example.messenger.ui.navigation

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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.messenger.MessengerApplication
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel
import com.example.messenger.ui.screens.CallScreen
import com.example.messenger.ui.screens.PrivateMessagesScreen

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
    val container = (LocalContext.current.applicationContext as MessengerApplication).container
    val messagesViewModel: PrivateMessagesViewModel = viewModel(
        key = "private-chat-$chatId",
        factory = PrivateMessagesViewModel.factory(chatId,
            container.messageRepo, container::reauthorizeDemo)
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