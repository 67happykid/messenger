package com.example.messenger.ui.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.server.RemoteServerDataSource
import com.example.messenger.data.server.ServerFailure
import com.example.messenger.data.server.ServerRepository
import com.example.messenger.data.server.ServerResult
import com.example.messenger.data.server.createServerHttpClient
import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import io.ktor.http.Url
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val members: List<ServerMember>,
    val catalogMemberCount: Int? = null
) {
    val memberCount: Int
        get() = catalogMemberCount ?: members.size
}

data class ServerUiState(
    val servers: List<ServerInfo> = emptyList(),
    val selectedServerId: Int? = null,
    val selectedChannelId: Int? = null,
    val messageDraft: String = "",
    val isMembersOpen: Boolean = false,
    val notice: String? = null,
    val detailStatus: ServerDetailStatus? = null
) {
    val selectedServer: ServerInfo?
        get() = servers.firstOrNull { it.id == selectedServerId }

    val selectedChannel: ServerChannel?
        get() = selectedServer?.channels?.firstOrNull { it.id == selectedChannelId }
}

sealed interface ServerListUiState {
    data object Loading : ServerListUiState
    data class Content(
        val servers: List<ServerInfo>,
        val hasMore: Boolean = false,
        val loadingMore: Boolean = false,
        val loadMoreIssue: ServerLoadIssue? = null
    ) : ServerListUiState
    data object Empty : ServerListUiState
    data object EmptySearch : ServerListUiState
    data class Error(val issue: ServerLoadIssue) : ServerListUiState
}

sealed interface ServerDetailStatus {
    data object Loading : ServerDetailStatus
    data class Error(val issue: ServerLoadIssue) : ServerDetailStatus
}

data class ServerLoadIssue(val message: String, val action: String, val retryAt: Instant? = null)

private fun ServerFailure.toIssue(): ServerLoadIssue = when (this) {
    ServerFailure.Unauthorized -> ServerLoadIssue("Сеанс истёк. Войдите снова.", "Войти снова")
    ServerFailure.NotFound -> ServerLoadIssue("Сервер не найден", "Обновить")
    is ServerFailure.Conflict -> ServerLoadIssue(
        if (staleCursor) "Список серверов изменился" else "Конфликт данных на сервере",
        "Перечитать данные"
    )
    is ServerFailure.RateLimited -> ServerLoadIssue("Слишком много запросов. Подождите.", "Повторить", retryAt)
    ServerFailure.ServerError -> ServerLoadIssue("Ошибка сервера", "Повторить")
    ServerFailure.Unavailable -> ServerLoadIssue("Не удалось связаться с сервером", "Повторить")
    ServerFailure.TimedOut -> ServerLoadIssue("Сервер не ответил вовремя", "Повторить")
    ServerFailure.InvalidData -> ServerLoadIssue("Не удалось прочитать данные сервера", "Повторить")
}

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

class ServerViewModel internal constructor(
    private val repository: ServerRepository,
    private val signIn: () -> Unit,
    private val clock: Clock = Clock.systemUTC()
) : ViewModel() {
    constructor() : this(LocalServerConnection.repository, LocalServerConnection::signIn)

    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState: StateFlow<ServerUiState> = _uiState.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _sortByName = MutableStateFlow(false)
    val sortByName: StateFlow<Boolean> = _sortByName.asStateFlow()

    private val _serverListState = MutableStateFlow<ServerListUiState>(ServerListUiState.Loading)
    val serverListState: StateFlow<ServerListUiState> = _serverListState.asStateFlow()

    private var pageJob: Job? = null
    private var detailJob: Job? = null
    private var nextCursor: String? = null
    private var listFailure: ServerFailure? = null
    private var detailFailure: ServerFailure? = null
    private var retryNotBefore: Instant? = null
    private var detailId: Int? = null
    private val hiddenServerIds = mutableSetOf<Int>()
    private var started = false

    fun start() {
        if (started) return
        started = true
        loadFirst()
    }

    fun setQuery(value: String) {
        val changed = value.trim() != _query.value.trim()
        _query.value = value
        if (changed && started) loadFirst(debounce = true)
    }

    fun setSortByName(value: Boolean) {
        if (value == _sortByName.value) return
        _sortByName.value = value
        if (started) loadFirst()
    }

    fun retryLoading() {
        val failure = listFailure ?: return
        if (!canRetry()) return
        if (failure == ServerFailure.Unauthorized) signIn()
        if (failure is ServerFailure.Conflict || _serverListState.value !is ServerListUiState.Content) {
            loadFirst()
        } else {
            loadMore()
        }
    }

    fun loadMore() {
        val state = _serverListState.value as? ServerListUiState.Content ?: return
        val cursor = nextCursor ?: return
        if (state.loadingMore || !canRetry()) return
        loadPage(cursor, state.servers)
    }

    private fun loadFirst(debounce: Boolean = false) {
        pageJob?.cancel()
        nextCursor = null
        if (!canRetry()) {
            val failure = ServerFailure.RateLimited(checkNotNull(retryNotBefore))
            listFailure = failure
            _serverListState.value = ServerListUiState.Error(failure.toIssue())
            return
        }
        loadPage(cursor = null, previous = emptyList(), debounce = debounce)
    }

    private fun loadPage(cursor: String?, previous: List<ServerInfo>, debounce: Boolean = false) {
        val text = _query.value.trim()
        val sorted = _sortByName.value
        listFailure = null
        _serverListState.value = if (cursor == null) {
            ServerListUiState.Loading
        } else {
            ServerListUiState.Content(previous, hasMore = true, loadingMore = true)
        }

        pageJob = viewModelScope.launch {
            if (debounce) delay(300)
            when (val result = repository.search(text, sorted, cursor)) {
                is ServerResult.Success -> {
                    nextCursor = result.value.nextCursor
                    val servers = (previous + result.value.items).distinctBy { it.id }
                        .filterNot { it.id in hiddenServerIds }
                    _serverListState.value = when {
                        servers.isNotEmpty() || nextCursor != null ->
                            ServerListUiState.Content(servers, hasMore = nextCursor != null)
                        text.isEmpty() -> ServerListUiState.Empty
                        else -> ServerListUiState.EmptySearch
                    }
                }
                is ServerResult.Failure -> {
                    listFailure = result.error
                    rememberRateLimit(result.error)
                    val issue = result.error.toIssue()
                    _serverListState.value = if (cursor == null) {
                        ServerListUiState.Error(issue)
                    } else {
                        ServerListUiState.Content(previous, hasMore = true, loadMoreIssue = issue)
                    }
                }
            }
        }
    }

    fun retryDetails() {
        val id = detailId ?: return
        if (!canRetry()) return
        if (detailFailure == ServerFailure.Unauthorized) signIn()
        openServer(id)
    }

    private fun openServer(id: Int) {
        detailJob?.cancel()
        detailId = id
        detailFailure = null

        if (_uiState.value.servers.any { it.id == id }) {
            _uiState.update { it.selectServer(id).copy(detailStatus = null) }
            return
        }
        if (!canRetry()) {
            showDetailFailure(ServerFailure.RateLimited(checkNotNull(retryNotBefore)))
            return
        }

        _uiState.update { it.selectServer(null).copy(detailStatus = ServerDetailStatus.Loading) }
        detailJob = viewModelScope.launch {
            when (val result = repository.details(id)) {
                is ServerResult.Success -> _uiState.update { state ->
                    state.copy(servers = state.servers + result.value, detailStatus = null).selectServer(id)
                }
                is ServerResult.Failure -> showDetailFailure(result.error)
            }
        }
    }

    private fun showDetailFailure(error: ServerFailure) {
        detailFailure = error
        rememberRateLimit(error)
        _uiState.update { it.selectServer(null).copy(detailStatus = ServerDetailStatus.Error(error.toIssue())) }
    }

    private fun canRetry(): Boolean = retryNotBefore?.isAfter(clock.instant()) != true

    private fun rememberRateLimit(error: ServerFailure) {
        if (error is ServerFailure.RateLimited) {
            retryNotBefore = maxOf(retryNotBefore ?: Instant.MIN, error.retryAt)
        }
    }

    fun onAction(action: ServerAction) {
        when (action) {
            is ServerAction.SelectServer -> {
                openServer(action.id)
                return
            }
            ServerAction.CloseServer -> {
                detailJob?.cancel()
                detailId = null
                detailFailure = null
            }
            else -> Unit
        }

        val before = _uiState.value
        _uiState.update { currentState ->
            when (action) {
                is ServerAction.SelectServer -> currentState
                is ServerAction.SelectChannel -> currentState.selectChannel(action.id)
                ServerAction.CloseChannel -> currentState.closeChannel()
                ServerAction.CloseServer -> currentState.selectServer(null).copy(detailStatus = null)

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
        val serverId = when (action) {
            is ServerAction.DeleteServer -> action.serverId
            is ServerAction.LeaveServer -> action.serverId
            else -> return
        }
        if (before.servers.any { it.id == serverId } && _uiState.value.servers.none { it.id == serverId }) {
            hiddenServerIds += serverId
            _serverListState.update { state ->
                if (state is ServerListUiState.Content) {
                    state.copy(servers = state.servers.filterNot { it.id == serverId })
                } else {
                    state
                }
            }
        }
    }
}

private object LocalServerConnection {
    private val endpoint = Url("http://127.0.0.1:8080/api/")
    @Volatile private var token = DEMO_SERVER_TOKEN
    private val client = createServerHttpClient(endpoint, { token })
    val repository = ServerRepository(RemoteServerDataSource(client, endpoint))

    fun signIn() {
        token = DEMO_SERVER_TOKEN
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
