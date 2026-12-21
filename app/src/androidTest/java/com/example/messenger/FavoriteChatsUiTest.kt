package com.example.messenger

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.domain.ChatSummary
import com.example.messenger.ui.screens.MainScreen
import com.example.messenger.ui.state.MainResult
import com.example.messenger.ui.state.MainUiState
import com.example.messenger.ui.theme.MessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteChatsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val chats = listOf(
        ChatSummary(
            id = 1,
            title = "Иван",
            lastMessage = "Ты на лекции?"
        ),
        ChatSummary(
            id = 2,
            title = "Никита",
            lastMessage = "Разбуди утром"
        )
    )

    private fun createState(
        items: List<ChatSummary> = chats,
        onlyFavorites: Boolean = false,
        query: String = ""
    ): MainUiState {
        return MainUiState(
            searchQuery = query,
            onlyFavorites = onlyFavorites,
            result = MainResult.Content(
                snapshot = ChatSnapshot(
                    items = items,
                    nextCursor = null,
                    lastRefreshAtMillis = 1000L
                ),
                isStale = false
            )
        )
    }

    @Test
    fun chatListDisplaysChats() {
        composeRule.setContent {
            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = createState()
                )
            }
        }

        composeRule.onNodeWithText("Иван")
            .assertIsDisplayed()

        composeRule.onNodeWithText("Никита")
            .assertIsDisplayed()
    }

    @Test
    fun favoritesCheckboxIsAccessible() {
        composeRule.setContent {
            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = createState()
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Только избранные")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHasClickAction()
            .assertIsOff()
    }

    @Test
    fun clickingFavoritesEnablesFilter() {
        composeRule.setContent {
            var favorites by remember {
                mutableStateOf(false)
            }

            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = createState(
                        items = if (favorites) {
                            chats.take(1)
                        } else {
                            chats
                        },
                        onlyFavorites = favorites
                    ),
                    onOnlyFavoritesChange = {
                        favorites = it
                    }
                )
            }
        }

        composeRule.onNodeWithText("Никита")
            .assertIsDisplayed()

        composeRule
            .onNodeWithContentDescription("Только избранные")
            .performClick()
            .assertIsOn()

        composeRule.onNodeWithText("Иван")
            .assertIsDisplayed()

        composeRule.onNodeWithText("Никита")
            .assertDoesNotExist()
    }

    @Test
    fun emptyFavoritesShowsMessage() {
        composeRule.setContent {
            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = createState(
                        items = emptyList(),
                        onlyFavorites = true
                    )
                )
            }
        }

        composeRule
            .onNodeWithText("Подходящие чаты не найдены")
            .assertIsDisplayed()
    }

    @Test
    fun clickingChatReturnsCorrectId() {
        var selectedChatId = -1

        composeRule.setContent {
            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = createState(),
                    onChatClick = { id ->
                        selectedChatId = id
                    }
                )
            }
        }

        composeRule.onNodeWithText("Иван")
            .performClick()

        composeRule.runOnIdle {
            assertEquals(1, selectedChatId)
        }
    }

    @Test
    fun offlineStateAllowsRetry() {
        var retryClicked = false

        composeRule.setContent {
            MessengerTheme(dynamicColor = false) {
                MainScreen(
                    inviteToken = null,
                    uiState = MainUiState(
                        result = MainResult.Offline
                    ),
                    onRetryClick = {
                        retryClicked = true
                    }
                )
            }
        }

        composeRule
            .onNodeWithText("Нет соединения с сервером")
            .assertIsDisplayed()

        composeRule
            .onNodeWithText("Повторить")
            .assertIsEnabled()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(retryClicked)
        }
    }
}