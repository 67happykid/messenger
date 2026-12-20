package com.example.messenger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import com.example.messenger.background.ChatSyncScheduler
import com.example.messenger.data.local.entity.SyncOperationEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatSyncUiState(
    val operation: SyncOperationEntity? = null,
    val workState: WorkInfo.State? = null,
    val isSubmitting: Boolean = false,
    val actionError: String? = null
) {
    val isActive: Boolean
        get() = operation?.status in setOf(
            SyncOperationEntity.STATUS_ENQUEUED,
            SyncOperationEntity.STATUS_RUNNING,
            SyncOperationEntity.STATUS_WAITING_RETRY
        )
}

private data class SyncActionState(
    val isSubmitting: Boolean = false,
    val error: String? = null
)

class ChatSyncViewModel(
    private val scheduler: ChatSyncScheduler
) : ViewModel() {

    private val actionState = MutableStateFlow(SyncActionState())

    val uiState = combine(
        scheduler.observeLatest(),
        scheduler.observeWorkInfos(),
        actionState
    ) { operation, workInfos, action ->
        val work = workInfos.firstOrNull {
            it.id.toString() == operation?.id
        }

        ChatSyncUiState(
            operation = operation,
            workState = work?.state,
            isSubmitting = action.isSubmitting,
            actionError = action.error
        )
    }
        .catch {
            emit(
                ChatSyncUiState(
                    actionError = "Не удалось прочитать состояние синхронизации"
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ChatSyncUiState()
        )

    fun start() {
        performAction {
            scheduler.start()
        }
    }

    fun cancel() {
        val operationId = uiState.value.operation?.id ?: return

        performAction {
            scheduler.cancel(operationId)
        }
    }

    private fun performAction(
        action: suspend () -> Unit
    ) {
        if (actionState.value.isSubmitting) return

        actionState.value = SyncActionState(
            isSubmitting = true
        )

        viewModelScope.launch {
            try {
                action()
                actionState.value = SyncActionState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                actionState.value = SyncActionState(
                    error = "Не удалось выполнить действие. Попробуйте ещё раз"
                )
            } finally {
                actionState.value = actionState.value.copy(
                    isSubmitting = false
                )
            }
        }
    }

    companion object {
        fun factory(
            scheduler: ChatSyncScheduler
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatSyncViewModel(scheduler)
            }
        }
    }
}