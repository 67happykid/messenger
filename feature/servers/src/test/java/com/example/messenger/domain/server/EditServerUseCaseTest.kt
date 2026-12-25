package com.example.messenger.domain.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class EditServerUseCaseTest {
    private fun server(role: ServerRole) = ServerInfo(
        1, "Группа", channels = emptyList(), members = listOf(ServerMember(ME, "Я", role))
    )

    private class FakeRepository(initial: ServerInfo) : ServerRepository {
        override val catalog = MutableStateFlow(ServerCatalog(listOf(initial), 1))
        override val syncStatus = flowOf(null)
        override suspend fun needsSync() = false
        override suspend fun saveChanges(before: ServerInfo, after: ServerInfo?): ServerFailure? {
            catalog.value = ServerCatalog(listOfNotNull(after), 2)
            return null
        }
    }

    @Test fun ownerMustTransferBeforeLeaving() = runBlocking {
        val repo = FakeRepository(server(ServerRole.OWNER))
        val result = EditServerUseCase(repo)(repo.catalog.value.servers, ServerEdit.LeaveServer(1))
        assertEquals(EditResult.OwnerCannotLeave, result)
        assertEquals(1, repo.catalog.value.servers.size)
    }

    @Test fun adminCanRenameButCannotDelete() = runBlocking {
        val repo = FakeRepository(server(ServerRole.ADMIN))
        val edit = EditServerUseCase(repo)
        assertEquals(EditResult.Saved, edit(repo.catalog.value.servers, ServerEdit.RenameServer(1, " Учёба ")))
        assertEquals(EditResult.OwnerRequired, edit(repo.catalog.value.servers, ServerEdit.DeleteServer(1)))
        assertEquals("Учёба", repo.catalog.value.servers.single().name)
    }

    @Test fun memberCannotCreateChannel() = runBlocking {
        val repo = FakeRepository(server(ServerRole.MEMBER))
        val action = ServerEdit.CreateChannel(1, "Новости", ChannelType.TEXT)
        assertEquals(EditResult.Denied, EditServerUseCase(repo)(repo.catalog.value.servers, action))
        assertEquals(0, repo.catalog.value.servers.single().channels.size)
    }
}
