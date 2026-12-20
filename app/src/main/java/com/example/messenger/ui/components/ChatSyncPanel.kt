package com.example.messenger.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.WorkInfo
import com.example.messenger.background.ChatSyncScheduler
import com.example.messenger.data.local.entity.SyncOperationEntity
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.viewmodel.ChatSyncViewModel
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

@Composable
fun ChatSyncPanel(
    scheduler: ChatSyncScheduler
) {
    val context = LocalContext.current

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Toast.makeText(
            context,
            if (granted) {
                "Уведомления разрешены"
            } else {
                "Результат синхронизации будет доступен в приложении"
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    val syncViewModel: ChatSyncViewModel = viewModel(
        factory = ChatSyncViewModel.factory(scheduler)
    )

    val state by syncViewModel.uiState.collectAsStateWithLifecycle()
    val operation = state.operation

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "Фоновая синхронизация",
            style = MaterialTheme.typography.titleSmall,
            color = AppTheme.colors.textColor
        )

        val statusText = when {
            operation == null ->
                "Синхронизация ещё не запускалась"

            !state.isActive ->
                when (operation.status) {
                    SyncOperationEntity.STATUS_SUCCEEDED ->
                        "Синхронизация завершена"

                    SyncOperationEntity.STATUS_CANCELLED ->
                        "Синхронизация отменена"

                    else ->
                        "Синхронизация не выполнена"
                }

            state.workState == WorkInfo.State.ENQUEUED ||
                    state.workState == WorkInfo.State.BLOCKED ->
                "Ожидание сети или повторного запуска"

            state.workState == WorkInfo.State.RUNNING ->
                "Получение чатов"

            else ->
                "Постановка задачи в очередь"
        }

        Text(
            text = statusText,
            color = AppTheme.colors.textColor,
            style = MaterialTheme.typography.bodySmall
        )

        if (state.isActive) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (operation != null) {
            Text(
                text = "Страниц: ${operation.pagesLoaded} " +
                        "Чатов: ${operation.chatsLoaded} " +
                        "Попыток: ${operation.attemptCount}",
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodySmall
            )
        }

        val errorMessage =
            state.actionError ?: operation?.errorMessage

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (Build.VERSION.SDK_INT >= 33) {
            TextButton(
                onClick = {
                    notificationPermission.launch(
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                }
            ) {
                Text("Разрешить уведомления")
            }
        }

        Row {
            TextButton(
                onClick = syncViewModel::start,
                enabled = !state.isSubmitting && !state.isActive
            ) {
                Text(
                    if (
                        operation?.status ==
                        SyncOperationEntity.STATUS_FAILED
                    ) {
                        "Повторить синхронизацию"
                    } else {
                        "Синхронизировать чаты"
                    }
                )
            }

            if (state.isActive) {
                TextButton(
                    onClick = syncViewModel::cancel,
                    enabled = !state.isSubmitting
                ) {
                    Text("Отменить")
                }
            }
        }
    }
}