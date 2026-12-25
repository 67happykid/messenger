package com.example.messenger.data.server

import com.example.messenger.domain.server.*
import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.messenger.ui.server.*
import io.ktor.http.Url
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServerRoomTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext as Application
    @get:Rule val migration = MigrationTestHelper(instrumentation, ServerDatabase::class.java)
    private val sample = ServerInfo(
        1, "Учёба", channels = listOf(ServerChannel(1, "general", ChannelType.TEXT, "Основные")),
        members = listOf(ServerMember(1, "Вы", ServerRole.OWNER))
    )
    private lateinit var db: ServerDatabase
    private lateinit var local: LocalServerDataSource

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, ServerDatabase::class.java).build()
        local = LocalServerDataSource(db)
    }

    @After fun close() { db.close() }

    @Test fun editDuringUploadIsNotLost() = runBlocking {
        local.replace(listOf(sample), 1)
        val first = sample.copy(name = "Первое")
        local.saveChanges(sample, first)
        val sent = db.servers().pending()
        assertEquals("Первое", local.patch(sent.single()).name)
        local.saveChanges(first, first.copy(name = "Второе"))
        local.replace(listOf(first), 2, sent, SyncOperation("first", SyncStatus.SUCCESS))
        assertEquals("Второе", local.catalog.first()!!.servers.single().name)
        val next = db.servers().pending()
        assertEquals("Второе", local.patch(next.single()).name)
        local.replace(listOf(first.copy(name = "Второе")), 3, next)
        assertTrue(db.servers().pending().isEmpty())
        assertEquals(SyncStatus.SUCCESS, db.servers().observeSync().first()!!.status)
    }

    @Test fun migrationKeepsRelations() = runBlocking {
        val name = "migration-lab9.db"
        migration.createDatabase(name, 1).apply {
            execSQL("INSERT INTO catalog VALUES (1)")
            execSQL("INSERT INTO servers VALUES (1, 'Учёба', NULL, 0, 1)")
            execSQL("INSERT INTO channels VALUES (1, 1, 'general', 'TEXT', 'Основные', 0)")
            execSQL("INSERT INTO members VALUES (1, 1, 'Вы', 'OWNER', 0)")
            close()
        }
        migration.runMigrationsAndValidate(name, 3, true, ServerDatabase.MIGRATION_1_2, ServerDatabase.MIGRATION_2_3).close()
        val disk = ServerDatabase.open(context, name)
        try {
            val cached = LocalServerDataSource(disk).catalog.first()!!
            assertEquals(sample, cached.servers.single())
            assertTrue(cached.isStale(System.currentTimeMillis()))
        } finally {
            disk.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun failedMemberInsertRollsBackEntireCatalog() = runBlocking {
        local.replace(listOf(sample), 123)
        try {
            local.replace(listOf(sample.copy(name = "Ошибка", members = sample.members + sample.members)), 999)
            fail("Expected a composite primary key violation")
        } catch (_: SQLiteConstraintException) {
            assertEquals(ServerCatalog(listOf(sample), 123), local.catalog.first())
        }
    }

    @Test fun localChangesSurviveRefreshAndDoNotHideNewMembers() = runBlocking {
        local.replace(listOf(sample), 1)
        local.saveChanges(sample, sample.copy(name = "Лекции", channels = emptyList()))
        val members = sample.members + ServerMember(2, "Иван", ServerRole.MEMBER)
        local.replace(listOf(sample.copy(members = members)), 2)
        val result = local.catalog.first()!!.search("ЛЕКЦ", true).single()
        assertEquals(members, result.members)
        assertTrue(result.channels.isEmpty())
        assertEquals("Лекции", result.name)
    }

    @Test fun offlineViewModelFollowsRoomAndSearchesWithoutRequests() = runBlocking {
        val url = Url("http://127.0.0.1:1/api/")
        val client = createServerHttpClient(url, { "test" })
        val repository = ServerRepositoryImpl(ServerApi(RemoteServerDataSource(client, url)), local)
        val vm = withContext(Dispatchers.Main) {
            manualViewModel(context, repository).apply { checkNetwork(true, false) }
        }
        try {
            withTimeout(5000) {
                val error = vm.serverListState.first { it is ServerListUiState.Error } as ServerListUiState.Error
                assertEquals("Нет сети", error.issue.message)
                local.replace(listOf(sample, sample.copy(id = 2, name = "Игры")), 1000)
                vm.setQuery("учЁБ")
                val state = vm.serverListState.first {
                    it is ServerListUiState.Content && it.servers.size == 1
                } as ServerListUiState.Content
                assertEquals(sample, state.servers.single())
                assertTrue(vm.sync.value.stale)
                withContext(Dispatchers.Main) { vm.onAction(ServerAction.SelectServer(1)) }
                assertEquals(sample, vm.uiState.value.selectedServer)
                local.replace(listOf(sample.copy(name = "Учёба 2")), 2000)
                vm.uiState.first { it.selectedServer?.name == "Учёба 2" }
                vm.setQuery("xyz")
                vm.serverListState.first { it == ServerListUiState.EmptySearch }
                local.replace(emptyList(), 3000)
                vm.setQuery("")
                vm.serverListState.first { it == ServerListUiState.Empty }
                Unit
            }
        } finally {
            vm.viewModelScope.cancel()
            client.close()
        }
    }

    @Test fun reopenedDiskCacheRefreshesOnlyWhenStaleOrRequested() = runBlocking {
        val name = "reopen-lab9.db"
        val original = ServerDatabase.open(context, name)
        try {
            LocalServerDataSource(original).replace(listOf(sample), 1)
        } finally {
            original.close()
        }
        val reopened = ServerDatabase.open(context, name)
        val server = MockWebServer().apply { start() }
        val url = Url("http://127.0.0.1:${server.port}/api/")
        val client = createServerHttpClient(url, { "test" })
        val repository = ServerRepositoryImpl(ServerApi(RemoteServerDataSource(client, url)), LocalServerDataSource(reopened))
        val vm = withContext(Dispatchers.Main) {
            manualViewModel(context, repository).apply { checkNetwork(true, false) }
        }
        try {
            withTimeout(8000) {
                assertEquals(sample, vm.uiState.first { it.servers.isNotEmpty() }.servers.single())
                assertEquals(0, server.requestCount)
                server.enqueue(MockResponse().setBody("""{"items":[]}"""))
                assertTrue(repository.needsSync())
                withContext(Dispatchers.Main) { vm.checkNetwork(true, true) }
                assertNull(repository.refresh())
                vm.sync.first { !it.stale && !it.refreshing && (it.updatedAt ?: 0) > 1 }
                vm.serverListState.first { it == ServerListUiState.Empty }
                assertFalse(repository.needsSync())
                assertEquals(1, server.requestCount)
                server.enqueue(MockResponse().setResponseCode(500))
                assertEquals(ServerFailure.ServerError, repository.refresh())
                assertEquals(2, server.requestCount)
                assertEquals(ServerListUiState.Empty, vm.serverListState.value)
            }
        } finally {
            vm.viewModelScope.cancel()
            client.close()
            server.shutdown()
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun failedSecondPagePreservesCacheAndSuccessfulRetryReplacesIt() = runBlocking {
        val server = MockWebServer().apply { start() }
        val url = Url("http://127.0.0.1:${server.port}/api/")
        val client = createServerHttpClient(url, { "test" })
        val repository = ServerRepositoryImpl(ServerApi(RemoteServerDataSource(client, url)), local)
        try {
            local.replace(listOf(sample), 10)
            val summary = """{"id":2,"name":"New","member_count":0}"""
            fun enqueuePage() {
                server.enqueue(MockResponse().setBody("""{"items":[$summary],"next_cursor":"next"}"""))
                server.enqueue(MockResponse().setBody("""{"server":$summary,"channels":[],"members":[]}"""))
            }
            enqueuePage()
            server.enqueue(MockResponse().setResponseCode(500))
            assertEquals(ServerFailure.ServerError, repository.refresh())
            assertEquals(ServerCatalog(listOf(sample), 10), local.catalog.first())
            enqueuePage()
            server.enqueue(MockResponse().setBody("""{"items":[]}"""))
            assertNull(repository.refresh())
            val cached = local.catalog.first()!!
            assertEquals(2, cached.servers.single().id)
            assertFalse(cached.isStale(cached.updatedAt + 299999))
            assertTrue(cached.isStale(cached.updatedAt + 300000))
        } finally {
            client.close()
            server.shutdown()
        }
    }
}
