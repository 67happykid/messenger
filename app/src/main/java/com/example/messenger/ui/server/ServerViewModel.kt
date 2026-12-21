package com.example.messenger.ui.server

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.messenger.data.server.*
import com.example.messenger.server.api.DEMO_SERVER_TOKEN
import io.ktor.http.Url
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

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

@Serializable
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
    val notice: String? = null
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
        val hasMore: Boolean = false
    ) : ServerListUiState
    data object Empty : ServerListUiState
    data object EmptySearch : ServerListUiState
    data class Error(val issue: ServerLoadIssue) : ServerListUiState
}

data class ServerLoadIssue(val message: String, val action: String, val retryAt: Instant? = null)

private fun ServerFailure.toIssue(): ServerLoadIssue = when (this) {
    ServerFailure.Storage -> ServerLoadIssue("Ошибка записи в базу", "Повторить")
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

data class SyncState(
    val updatedAt: Long? = null,
    val refreshing: Boolean = false,
    val stale: Boolean = false,
    val issue: ServerLoadIssue? = null
)

private val Context.serverPreferences by preferencesDataStore("server_preferences")
private val sortKey = booleanPreferencesKey("sort_by_name")

class ServerViewModel internal constructor(
    application: Application,
    private val repository: ServerRepository
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, LocalServerConnection.repository(application))
    private val preferences = application.serverPreferences
    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState = _uiState.asStateFlow()
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    val sortByName = preferences.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { it[sortKey] ?: false }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val cache = MutableStateFlow<ServerCatalog?>(null)
    private val _sync = MutableStateFlow(SyncState())
    val sync = _sync.asStateFlow()
    private val limit = MutableStateFlow(5)
    private var failure: ServerFailure? = null
    private var networkChecked = false
    private var allowed = false
    private var connected = false
    private var loaded = false
    private var lastAttempt: Long? = null
    private var saving = false

    val serverListState = combine(cache, query, sortByName, limit, sync) { catalog, text, sort, count, status ->
        if (catalog == null) {
            status.issue?.let { ServerListUiState.Error(it) } ?: ServerListUiState.Loading
        } else {
            val matches = catalog.search(text, sort)
            when {
                matches.isNotEmpty() -> ServerListUiState.Content(matches.take(count), matches.size > count)
                text.isBlank() -> ServerListUiState.Empty
                else -> ServerListUiState.EmptySearch
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ServerListUiState.Loading)

    init {
        viewModelScope.launch {
            repository.catalog.collect { catalog ->
                cache.value = catalog
                val servers = catalog?.servers.orEmpty()
                _uiState.update { previous ->
                    val next = previous.copy(servers = servers)
                    when {
                        next.selectedServer == null -> next.selectServer(null)
                        next.selectedChannel?.type != ChannelType.TEXT -> next.closeChannel()
                        else -> next
                    }
                }
                loaded = true
                checkFreshness()
            }
        }
    }

    fun checkNetwork(permission: Boolean, available: Boolean) {
        val restored = (!allowed || !connected) && permission && available
        networkChecked = true
        allowed = permission
        connected = available
        if (restored) lastAttempt = null
        checkFreshness()
    }

    private fun checkFreshness() {
        if (!loaded || !networkChecked) return
        val now = System.currentTimeMillis()
        val catalog = cache.value
        val expired = catalog == null || catalog.isStale(now)
        val issue = when {
            !allowed -> ServerLoadIssue("Для обновления нужен доступ к локальной сети", "Разрешить доступ")
            !connected -> ServerLoadIssue("Нет сети", "Повторить")
            else -> failure?.toIssue()
        }
        _sync.update { it.copy(
            updatedAt = catalog?.updatedAt, stale = expired || issue != null, issue = issue
        ) }
        val retryDue = lastAttempt?.let { now - it >= 30_000 || now < it } ?: true
        if (allowed && connected && (expired || failure != null) && retryDue) retryLoading()
    }

    fun setQuery(value: String) {
        limit.value = 5
        _query.value = value
    }

    fun setSortByName(value: Boolean) {
        limit.value = 5
        viewModelScope.launch {
            try {
                preferences.edit { it[sortKey] = value }
            } catch (_: IOException) {
                _uiState.update { it.copy(notice = "Не удалось сохранить сортировку") }
            }
        }
    }

    fun loadMore() { limit.value += 5 }

    fun retryLoading() {
        if (!allowed || !connected || sync.value.refreshing) return
        if (sync.value.issue?.retryAt?.isAfter(Instant.now()) == true) return
        if (failure == ServerFailure.Unauthorized) LocalServerConnection.signIn()
        _sync.update { it.copy(refreshing = true, issue = null) }
        viewModelScope.launch {
            failure = repository.refresh()
            lastAttempt = System.currentTimeMillis()
            _sync.update { it.copy(refreshing = false) }
            checkFreshness()
        }
    }

    fun offlineNotice() {
        _uiState.update { it.copy(notice = "Для управления сервером восстановите связь и обновите данные") }
    }

    fun onAction(action: ServerAction) {
        val before = _uiState.value
        val next = with(before) {
            when (action) {
                is ServerAction.SelectServer -> selectServer(action.id)
                is ServerAction.SelectChannel -> selectChannel(action.id)
                ServerAction.CloseChannel -> closeChannel()
                ServerAction.CloseServer -> selectServer(null)
                is ServerAction.DraftChanged -> copy(messageDraft = action.value)
                is ServerAction.MembersOpen -> copy(isMembersOpen = action.value)
                ServerAction.NoticeShown -> copy(notice = null)
                is ServerAction.RenameServer -> renameServer(action)
                is ServerAction.SetAvatar -> setAvatar(action)
                is ServerAction.CreateChannel -> createChannel(action)
                is ServerAction.EditChannel -> editChannel(action)
                is ServerAction.DeleteChannel -> deleteChannel(action)
                is ServerAction.ChangeRole -> changeRole(action)
                is ServerAction.KickMember -> kickMember(action)
                is ServerAction.LeaveServer -> leaveServer(action.serverId)
                is ServerAction.DeleteServer -> deleteServer(action.serverId)
            }
        }
        if (before.servers == next.servers) {
            _uiState.value = next
            return
        }
        if (!allowed || !connected || saving || failure != null) {
            _uiState.update { it.copy(notice = if (saving) "Сохранение…" else "Для изменений обновите данные при наличии сети") }
            return
        }
        val updated = next.servers.associateBy { it.id }
        val original = before.servers.first { it != updated[it.id] }
        saving = true
        viewModelScope.launch {
            try {
                val error = repository.saveChanges(original, updated[original.id])
                if (error != null) {
                    failure = error
                    lastAttempt = System.currentTimeMillis()
                    checkFreshness()
                    _uiState.update { it.copy(notice = "Изменения не сохранены. " + error.toIssue().message) }
                }
            } finally {
                saving = false
            }
        }
    }
}

private object LocalServerConnection {
    private val endpoint = Url("http://127.0.0.1:8080/api/")
    @Volatile private var token = DEMO_SERVER_TOKEN
    private val client = createServerHttpClient(endpoint, { token })
    private var instance: ServerRepository? = null

    @Synchronized
    fun repository(context: Context): ServerRepository = instance ?: ServerRepository(
        ServerApi(RemoteServerDataSource(client, endpoint)),
        LocalServerDataSource(ServerDatabase.open(context.applicationContext))
    ).also { instance = it }

    fun signIn() { token = DEMO_SERVER_TOKEN }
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
