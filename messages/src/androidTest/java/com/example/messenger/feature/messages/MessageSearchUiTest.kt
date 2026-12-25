package com.example.messenger.feature.messages

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.example.messenger.search.SearchFixture
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.messenger.domain.message.MessageError
import com.example.messenger.ui.screens.MessageColors
import com.example.messenger.ui.screens.PrivateMessagesScreen
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageSearchUiTest {
    @get:Rule val compose = createComposeRule()

    private val fixture = SearchFixture()
    private lateinit var model: PrivateMessagesViewModel

    @Before
    fun openChat() {
        compose.runOnUiThread { model = fixture.viewModel() }
        compose.setContent {
            MaterialTheme {
                PrivateMessagesScreen(
                    colors = MessageColors(
                        Color.White, Color.LightGray, Color.Black,
                        Color.Yellow, Color.White, Color.White
                    ),
                    viewModel = model,
                    chatTitle = "Чат 7"
                )
            }
        }
        awaitText(fixture.other.text)
    }

    @After
    fun closeChat() {
        if (::model.isInitialized) compose.runOnUiThread { model.viewModelScope.cancel() }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun enterQuery() {
        val hint = hasText("Search")
        compose.onNode(hasSetTextAction() and (hint or hasAnyDescendant(hint)))
            .performTextReplacement("план")
    }

    @Test
    fun searchShowsMatchesAndAccessibleClearButtonRestoresHistory() {
        compose.runOnIdle {
            fixture.answer = {
                fixture.addRemoteMatch()
                null
            }
        }
        enterQuery()
        awaitText(fixture.remote.text)
        compose.onNodeWithText(fixture.cached.text).assertIsDisplayed()
        compose.onNodeWithText(fixture.other.text).assertDoesNotExist()
        compose.onNodeWithContentDescription("Очистить поиск")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHasClickAction()
            .performClick()
        awaitText(fixture.other.text)
        compose.onNodeWithText(fixture.remote.text).assertDoesNotExist()
        compose.onNodeWithContentDescription("Очистить поиск").assertDoesNotExist()
    }

    @Test
    fun failedSearchKeepsCachedMatchAndRetryDisplaysServerMatch() {
        compose.runOnIdle {
            fixture.answer = {
                if (fixture.requests.size == 1) {
                    MessageError.Timeout
                } else {
                    fixture.addRemoteMatch()
                    null
                }
            }
        }
        enterQuery()
        awaitText("Повторить")
        awaitText(fixture.cached.text)
        compose.onNodeWithText(fixture.remote.text).assertDoesNotExist()
        compose.onNodeWithText("Повторить").assertHasClickAction().performClick()
        awaitText(fixture.remote.text)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Повторить").fetchSemanticsNodes().isEmpty()
        }
        compose.runOnIdle {
            assertEquals(listOf(7 to "план", 7 to "план"), fixture.requests)
        }
    }
}
