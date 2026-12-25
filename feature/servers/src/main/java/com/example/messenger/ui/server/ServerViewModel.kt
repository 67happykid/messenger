package com.example.messenger.ui.server

import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import com.example.messenger.domain.server.*
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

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

private fun ServerFailure.toIssue() = ServerLoadIssue(
    description(),
    when (this) {
        ServerFailure.Unauthorized -> "Войти снова"
        ServerFailure.NotFound -> "Обновить"
        is ServerFailure.Conflict -> "Перечитать данные"
        else -> "Повторить"
    },
    (this as? ServerFailure.RateLimited)?.retryAt
)

sealed interface ServerAction {
    data class SelectServer(val id: Int) : ServerAction
    data class SelectChannel(val id: Int) : ServerAction
    data object CloseChannel : ServerAction
    data object CloseServer : ServerAction

    data class DraftChanged(val value: String) : ServerAction
    data class MembersOpen(val value: Boolean) : ServerAction

    data object NoticeShown : ServerAction
}

data class SyncState(
    val updatedAt: Long? = null,
    val refreshing: Boolean = false,
    val progress: String? = null,
    val stale: Boolean = false,
    val issue: ServerLoadIssue? = null
)

@HiltViewModel
internal class ServerViewModel @Inject constructor(
    private val repository: ServerRepository,
    private val scheduler: SyncScheduler,
    private val preferences: SortPreferences,
    private val editServer: EditServerUseCase
) : ViewModel() {
    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState = _uiState.asStateFlow()
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    val sortByName = preferences.byName.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val cache = MutableStateFlow<ServerCatalog?>(null)
    private val _sync = MutableStateFlow(SyncState())
    val sync = _sync.asStateFlow()
    private val limit = MutableStateFlow(5)
    private var operation: SyncProgress? = null
    private var allowed = false
    private var connected = false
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
                updateStatus()
            }
        }
        viewModelScope.launch {
            scheduler.reconcile()
            repository.syncStatus.collect {
                operation = it
                updateStatus()
            }
        }
    }

    fun opened(permission: Boolean) {
        allowed = permission
        updateStatus()
        if (!permission) return
        scheduler.schedulePeriodic()
        viewModelScope.launch {
            if (repository.needsSync()) {
                retryLoading()
            }
        }
    }

    fun checkNetwork(permission: Boolean, available: Boolean) {
        allowed = permission
        connected = available
        updateStatus()
    }

    private fun updateStatus() {
        val catalog = cache.value
        val task = operation
        val progress = when (task?.status) {
            SyncStatus.QUEUED -> "В очереди"
            SyncStatus.RUNNING -> "Получено серверов: ${task.completed}"
            SyncStatus.RETRYING -> "${task.message}. Ожидание повтора (${task.attempt}/3)"
            else -> null
        }
        val issue = when {
            !allowed -> ServerLoadIssue("Для обновления нужен доступ к локальной сети", "Разрешить доступ")
            progress != null -> null
            task?.status == SyncStatus.FAILED -> ServerLoadIssue(
                task.message.ifBlank { "Ошибка синхронизации" }, "Повторить", Instant.ofEpochMilli(task.retryAt)
            )
            task?.status == SyncStatus.CANCELLED -> ServerLoadIssue("Обновление отменено", "Повторить")
            !connected -> ServerLoadIssue("Нет сети", "Повторить")
            else -> null
        }
        _sync.value = SyncState(
            updatedAt = catalog?.updatedAt,
            refreshing = progress != null && allowed,
            progress = if (!connected && progress != null) "Ожидание сети" else progress,
            stale = catalog == null || catalog.isStale(System.currentTimeMillis()) || issue != null,
            issue = issue
        )
    }

    fun setQuery(value: String) {
        limit.value = 5
        _query.value = value
    }

    fun setSortByName(value: Boolean) {
        limit.value = 5
        viewModelScope.launch {
            try {
                preferences.setByName(value)
            } catch (_: IOException) {
                _uiState.update { it.copy(notice = "Не удалось сохранить сортировку") }
            }
        }
    }

    fun loadMore() { limit.value += 5 }

    fun retryLoading() {
        if (!allowed || sync.value.refreshing || sync.value.issue?.retryAt?.isAfter(Instant.now()) == true) return
        viewModelScope.launch { scheduler.request() }
    }

    fun cancelSync() {
        viewModelScope.launch { scheduler.cancel() }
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
            }
        }
        _uiState.value = next
    }

    private fun notice(message: String) {
        _uiState.update { it.copy(notice = message) }
    }

    fun onEdit(edit: ServerEdit) {
        if (saving) {
            _uiState.update { it.copy(notice = "Сохранение…") }
            return
        }
        saving = true
        viewModelScope.launch {
            try {
                when (val result = editServer(_uiState.value.servers, edit)) {
                    EditResult.Saved -> if (allowed) launch { scheduler.requestAfterEdit() }
                    EditResult.Unchanged -> Unit
                    EditResult.OwnerCannotLeave -> notice("Владелец должен сначала передать сервер")
                    EditResult.OwnerRequired -> notice("Удалить сервер может только владелец")
                    EditResult.Denied -> notice("Недостаточно прав")
                    is EditResult.Failed -> notice("Изменения не сохранены. " + result.error.toIssue().message)
                }
            } finally {
                saving = false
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
