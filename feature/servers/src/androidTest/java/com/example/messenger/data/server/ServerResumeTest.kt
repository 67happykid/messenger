package com.example.messenger.data.server

import com.example.messenger.domain.server.*
import android.app.Application
import android.net.ConnectivityManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.messenger.ui.navigation.ObserveServerNetwork
import com.example.messenger.ui.server.ServerViewModel
import io.ktor.http.Url
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test

class ServerResumeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun resumeClearsOfflineWarningAfterBackgroundSync() {
        val app: Application = compose.activity.application
        assumeNotNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val db = Room.inMemoryDatabaseBuilder(app, ServerDatabase::class.java).build()
        val local = LocalServerDataSource(db)
        val url = Url("http://127.0.0.1:1/api/")
        val client = createServerHttpClient(url, { "test" })
        val repository = ServerRepositoryImpl(ServerApi(RemoteServerDataSource(client, url)), local)
        val vm = compose.runOnUiThread { manualViewModel(app, repository) }
        try {
            compose.setContent { ObserveServerNetwork(true, vm) }
            val scenario = compose.activityRule.scenario
            scenario.moveToState(Lifecycle.State.CREATED)
            // Воспроизводим пропущенное событие подключения, не выключая сеть телефона.
            compose.runOnUiThread { vm.checkNetwork(true, false) }
            val now = System.currentTimeMillis()
            runBlocking {
                local.replace(emptyList(), now, success = SyncOperation("background", SyncStatus.SUCCESS))
            }
            compose.waitUntil(5000) { vm.sync.value.updatedAt == now }
            assertEquals("Нет сети", vm.sync.value.issue?.message)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(5000) { vm.sync.value.issue == null && !vm.sync.value.stale }
            assertEquals(now, vm.sync.value.updatedAt)
        } finally {
            vm.viewModelScope.cancel()
            client.close()
            db.close()
        }
    }
}
