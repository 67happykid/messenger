package com.example.messenger

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

class ServersNavigationTest {
    companion object {
        @JvmStatic @BeforeClass
        fun prepareIsolatedApp() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val name = instrumentation.targetContext.packageName
            assumeTrue(name == "com.example.messenger.lab11check")
        }
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun opensServerSearchFromMainRoute() {
        val search = "Открыть поиск серверов"
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription(search).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(search).performClick()
        compose.onNodeWithText("Поиск серверов").assertExists()
    }
}
