package com.example.messenger.ui.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.server.ServerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ServerRole {
    OWNER,
    ADMIN,
    MEMBER
}

enum class ChannelType {
    TEXT,
    VOICE
}

data class ServerMember(
    val id: Int,
    val name: String,
    val role: ServerRole
)

data class ServerChannel(
    val id: Int,
    val name: String,
    val type: ChannelType,
    val category: String
)

data class ServerInfo(
    val id: Int,
    val name: String,
    val avatarUri: String? = null,
    val channels: List<ServerChannel>,
    val members: List<ServerMember>
) {
    val memberCount: Int
        get() = members.size
}

data class ServerUiState(
    val servers: List<ServerInfo> = emptyList(),
    val selectedServerId: Int? = null,
    val selectedChannelId: Int? = null,
    val messageDraft: String = "",
    val isMembersOpen: Boolean = false,
    val notice: String? = null,
    val catalogStatus: ServerCatalogStatus = ServerCatalogStatus.LOADING
) {
    val selectedServer: ServerInfo?
        get() = servers.firstOrNull { it.id == selectedServerId }

    val selectedChannel: ServerChannel?
        get() = selectedServer?.channels?.firstOrNull { it.id == selectedChannelId }
}

enum class ServerCatalogStatus {
    LOADING,
    LOADED,
    FAILED
}

sealed interface ServerListUiState {
    data object Loading : ServerListUiState
    data class Content(val servers: List<ServerInfo>) : ServerListUiState
    data object Empty : ServerListUiState
    data object EmptySearch : ServerListUiState
    data class Error(val canRetryLoad: Boolean) : ServerListUiState
}

private data class ServerSearchInput(
    val query: String,
    val sortByName: Boolean,
    val servers: List<ServerInfo>,
    val status: ServerCatalogStatus
)

sealed interface ServerAction {
    data class SelectServer(val id: Int) : ServerAction
    data class SelectChannel(val id: Int) : ServerAction
    data object CloseChannel : ServerAction
    data object CloseServer : ServerAction

    data class DraftChanged(val value: String) : ServerAction
    data class MembersOpen(val value: Boolean) : ServerAction

    data class RenameServer(val id: Int, val name: String) : ServerAction
    data class SetAvatar(val id: Int, val uri: String) : ServerAction

    data class CreateChannel(
        val serverId: Int,
        val name: String,
        val type: ChannelType
    ) : ServerAction

    data class EditChannel(
        val serverId: Int,
        val channelId: Int,
        val name: String,
        val type: ChannelType
    ) : ServerAction

    data class DeleteChannel(val serverId: Int, val channelId: Int) : ServerAction
    data class ChangeRole(val serverId: Int, val memberId: Int, val role: ServerRole) : ServerAction
    data class KickMember(val serverId: Int, val memberId: Int) : ServerAction
    data class LeaveServer(val serverId: Int) : ServerAction
    data class DeleteServer(val serverId: Int) : ServerAction
    data object NoticeShown : ServerAction
}

class ServerViewModel : ViewModel() {
    private val repository = ServerRepository()
    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState: StateFlow<ServerUiState> = _uiState.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _sortByName = MutableStateFlow(false)
    val sortByName: StateFlow<Boolean> = _sortByName.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val serverListState: StateFlow<ServerListUiState> = combine(
        query.map { it.trim() }.distinctUntilChanged(),
        sortByName,
        uiState.map { it.servers to it.catalogStatus }.distinctUntilChanged()
    ) { text, sorted, (servers, status) ->
        ServerSearchInput(text, sorted, servers, status)
    }.flatMapLatest { input ->
        flow {
            val result = when (input.status) {
                ServerCatalogStatus.LOADING -> ServerListUiState.Loading
                ServerCatalogStatus.FAILED -> ServerListUiState.Error(canRetryLoad = true)
                ServerCatalogStatus.LOADED -> searchServers(input)
            }
            emit(result)
        }.catch { error ->
            if (error is CancellationException) throw error
            if (error !is Exception) throw error
            emit(ServerListUiState.Error(canRetryLoad = false))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ServerListUiState.Loading)

    init {
        loadServers()
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setSortByName(value: Boolean) {
        _sortByName.value = value
    }

    fun retryLoading() {
        if (_uiState.value.catalogStatus == ServerCatalogStatus.FAILED) loadServers()
    }

    private fun loadServers() {
        _uiState.update { it.copy(catalogStatus = ServerCatalogStatus.LOADING) }

        viewModelScope.launch {
            try {
                val servers = repository.loadServers()
                _uiState.update {
                    it.copy(servers = servers, catalogStatus = ServerCatalogStatus.LOADED)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { it.copy(catalogStatus = ServerCatalogStatus.FAILED) }
            }
        }
    }

    private suspend fun searchServers(input: ServerSearchInput): ServerListUiState {
        if (input.servers.isEmpty()) return ServerListUiState.Empty

        val matches = repository.searchServers(input.servers, input.query, input.sortByName)
        return if (matches.isEmpty()) {
            ServerListUiState.EmptySearch
        } else {
            ServerListUiState.Content(matches)
        }
    }

    fun onAction(action: ServerAction) {
        _uiState.update { currentState ->
            when (action) {
                is ServerAction.SelectServer -> currentState.selectServer(action.id)
                is ServerAction.SelectChannel -> currentState.selectChannel(action.id)
                ServerAction.CloseChannel -> currentState.closeChannel()
                ServerAction.CloseServer -> currentState.selectServer(null)

                is ServerAction.DraftChanged -> currentState.copy(messageDraft = action.value)
                is ServerAction.MembersOpen -> currentState.copy(isMembersOpen = action.value)

                is ServerAction.RenameServer -> currentState.renameServer(action)
                is ServerAction.SetAvatar -> currentState.setAvatar(action)
                is ServerAction.CreateChannel -> currentState.createChannel(action)
                is ServerAction.EditChannel -> currentState.editChannel(action)
                is ServerAction.DeleteChannel -> currentState.deleteChannel(action)
                is ServerAction.ChangeRole -> currentState.changeRole(action)
                is ServerAction.KickMember -> currentState.kickMember(action)
                is ServerAction.LeaveServer -> currentState.leaveServer(action.serverId)
                is ServerAction.DeleteServer -> currentState.deleteServer(action.serverId)

                ServerAction.NoticeShown -> currentState.copy(notice = null)
            }
        }
    }
}

private fun ServerUiState.selectServer(serverId: Int?): ServerUiState {
    if (serverId != null && servers.none { it.id == serverId }) return this

    return copy(
        selectedServerId = serverId,
        selectedChannelId = null,
        messageDraft = "",
        isMembersOpen = false
    )
}

private fun ServerUiState.selectChannel(channelId: Int): ServerUiState {
    val channel = selectedServer?.channels?.firstOrNull { it.id == channelId }
    if (channel?.type != ChannelType.TEXT) return this

    return copy(
        selectedChannelId = channelId,
        messageDraft = ""
    )
}

private fun ServerUiState.closeChannel(): ServerUiState = copy(
    selectedChannelId = null,
    messageDraft = ""
)

private fun ServerUiState.renameServer(action: ServerAction.RenameServer): ServerUiState {
    val name = action.name.trim()
    if (name.isEmpty()) return this

    return updateServer(action.id, minimumRole = ServerRole.ADMIN) { server ->
        server.copy(name = name.take(MAX_NAME_LENGTH))
    }
}

private fun ServerUiState.setAvatar(action: ServerAction.SetAvatar): ServerUiState {
    return updateServer(action.id, minimumRole = ServerRole.ADMIN) { server ->
        server.copy(avatarUri = action.uri)
    }
}

private fun ServerUiState.createChannel(action: ServerAction.CreateChannel): ServerUiState {
    val name = action.name.trim()
    if (name.isEmpty()) return this

    val nextId = maxOf(
        FIRST_NEW_CHANNEL_ID,
        (servers.flatMap { it.channels }.maxOfOrNull { it.id } ?: 0) + 1
    )
    val channel = ServerChannel(
        id = nextId,
        name = name.take(MAX_NAME_LENGTH),
        type = action.type,
        category = action.type.defaultCategory()
    )

    return updateServer(action.serverId, minimumRole = ServerRole.ADMIN) { server ->
        server.copy(channels = server.channels + channel)
    }
}

private fun ServerUiState.editChannel(action: ServerAction.EditChannel): ServerUiState {
    val name = action.name.trim()
    if (name.isEmpty()) return this

    val updatedState = updateServer(action.serverId, minimumRole = ServerRole.ADMIN) { server ->
        server.copy(
            channels = server.channels.map { channel ->
                if (channel.id == action.channelId) {
                    channel.copy(
                        name = name.take(MAX_NAME_LENGTH),
                        type = action.type,
                        category = action.type.defaultCategory()
                    )
                } else {
                    channel
                }
            }
        )
    }

    val changedToVoice = updatedState.selectedChannelId == action.channelId &&
        updatedState.selectedChannel?.type == ChannelType.VOICE

    return if (changedToVoice) updatedState.closeChannel() else updatedState
}

private fun ServerUiState.deleteChannel(action: ServerAction.DeleteChannel): ServerUiState {
    val updatedState = updateServer(action.serverId, minimumRole = ServerRole.ADMIN) { server ->
        server.copy(channels = server.channels.filterNot { it.id == action.channelId })
    }

    val deletedOpenChannel = updatedState.selectedChannelId == action.channelId &&
        updatedState.selectedChannel == null

    return if (deletedOpenChannel) updatedState.closeChannel() else updatedState
}

private fun ServerUiState.changeRole(action: ServerAction.ChangeRole): ServerUiState {
    return updateServer(action.serverId, minimumRole = ServerRole.OWNER) { server ->
        server.copy(
            members = server.members.map { member ->
                val canChangeThisMember = member.id == action.memberId &&
                    member.id != CURRENT_USER_ID &&
                    member.role != ServerRole.OWNER &&
                    action.role != ServerRole.OWNER

                if (canChangeThisMember) member.copy(role = action.role) else member
            }
        )
    }
}

private fun ServerUiState.kickMember(action: ServerAction.KickMember): ServerUiState {
    return updateServer(action.serverId, minimumRole = ServerRole.ADMIN) { server ->
        val myRole = server.myRole()
        val remainingMembers = server.members.filterNot { member ->
            val isTarget = member.id == action.memberId
            val isProtected = member.id == CURRENT_USER_ID || member.role == ServerRole.OWNER
            val canKickRole = myRole == ServerRole.OWNER || member.role == ServerRole.MEMBER

            isTarget && !isProtected && canKickRole
        }
        server.copy(members = remainingMembers)
    }
}

private fun ServerUiState.leaveServer(serverId: Int): ServerUiState {
    val server = servers.firstOrNull { it.id == serverId }
    if (server == null || server.myRole() == ServerRole.OWNER) {
        return copy(notice = "Владелец должен сначала передать сервер")
    }

    return removeServer(serverId)
}

private fun ServerUiState.deleteServer(serverId: Int): ServerUiState {
    val server = servers.firstOrNull { it.id == serverId }
    if (server?.myRole() != ServerRole.OWNER) {
        return copy(notice = "Удалить сервер может только владелец")
    }

    return removeServer(serverId)
}

private fun ServerUiState.updateServer(
    serverId: Int,
    minimumRole: ServerRole,
    change: (ServerInfo) -> ServerInfo
): ServerUiState {
    val server = servers.firstOrNull { it.id == serverId } ?: return this
    if (!server.myRole().hasPermission(minimumRole)) {
        return copy(notice = "Недостаточно прав")
    }

    return copy(
        servers = servers.map { currentServer ->
            if (currentServer.id == serverId) change(currentServer) else currentServer
        }
    )
}

private fun ServerUiState.removeServer(serverId: Int): ServerUiState {
    val remainingServers = servers.filterNot { it.id == serverId }

    return copy(
        servers = remainingServers,
        selectedServerId = selectedServerId?.takeUnless { it == serverId },
        selectedChannelId = null,
        messageDraft = "",
        isMembersOpen = false
    )
}

private fun ChannelType.defaultCategory(): String = when (this) {
    ChannelType.TEXT -> "ТЕКСТОВЫЕ КАНАЛЫ"
    ChannelType.VOICE -> "ГОЛОСОВЫЕ КАНАЛЫ"
}

const val ME = 1
private const val CURRENT_USER_ID = ME
private const val MAX_NAME_LENGTH = 80
private const val FIRST_NEW_CHANNEL_ID = 10000

fun ServerInfo.myRole(): ServerRole? = members.firstOrNull { it.id == ME }?.role

fun ServerRole?.canManage(): Boolean = this == ServerRole.OWNER || this == ServerRole.ADMIN

private fun ServerRole?.hasPermission(minimumRole: ServerRole): Boolean = when (minimumRole) {
    ServerRole.OWNER -> this == ServerRole.OWNER
    ServerRole.ADMIN -> canManage()
    ServerRole.MEMBER -> this != null
}
