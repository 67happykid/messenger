package com.example.messenger.feature.messages

import androidx.lifecycle.viewModelScope
import com.example.messenger.domain.message.MessageError
import com.example.messenger.domain.usecase.message.ObserveMessagesUseCase
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import com.example.messenger.search.SearchFixtureп
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MessageSearchUnitTest {
    private val fixture = SearchFixture()

    private fun withScreen(block: suspend TestScope.(PrivateMessagesViewModel) -> Unit) {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val model = fixture.viewModel()
                try {
                    runCurrent()
                    block(model)
                } finally {
                    model.viewModelScope.coroutineContext.job.cancelAndJoin()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun onlyLastTrimmedQueryIsSentAfter300ms() = withScreen { model ->
        model.updateSearchQuery("Пл")
        advanceTimeBy(200)
        model.updateSearchQuery("  План  ")
        advanceTimeBy(299)
        runCurrent()
        assertTrue(fixture.requests.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(7 to "План"), fixture.requests)
        model.updateSearchQuery("План")
        advanceTimeBy(301)
        assertEquals(1, fixture.requests.size)
    }

    @Test
    fun clearingBeforeDebounceDoesNotSendARequest() = withScreen { model ->
        model.updateSearchQuery("План")
        advanceTimeBy(299)
        model.updateSearchQuery("   ")
        advanceTimeBy(301)
        assertTrue(fixture.requests.isEmpty())
        assertEquals("", model.uiState.value.submittedSearchQuery)
        assertTrue(model.uiState.value.searchResults.isEmpty())
    }

    @Test
    fun clearingCancelsAnInFlightSearch() = withScreen { model ->
        var cancelled = false
        fixture.answer = {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        model.updateSearchQuery("План")
        advanceTimeBy(301)
        assertEquals(listOf(7 to "План"), fixture.requests)
        model.updateSearchQuery("")
        runCurrent()
        assertTrue(cancelled)
        assertNull(model.uiState.value.searchError)
    }

    @Test
    fun retryRepeatsFailedQueryAndClearsError() = withScreen { model ->
        fixture.answer = { MessageError.Connection }
        model.updateSearchQuery("План")
        advanceTimeBy(301)
        assertEquals(MessageError.Connection, model.uiState.value.searchError)
        fixture.answer = { null }
        model.retrySearch()
        runCurrent()
        assertEquals(listOf(7 to "План", 7 to "План"), fixture.requests)
        assertNull(model.uiState.value.searchError)
    }

    @Test
    fun matchesIgnoreCaseAndDoNotExpandLoadedHistory() = runTest {
        fixture.addRemoteMatch()
        val observe = ObserveMessagesUseCase(fixture.repository)
        val results = observe(7, flowOf("пЛаН")).first()
        assertEquals(listOf(fixture.remote, fixture.cached), results.matches)
        assertEquals(listOf(fixture.cached, fixture.other), results.history)
        assertTrue(observe(7, flowOf("нет совпадений")).first().matches.isEmpty())
    }
}