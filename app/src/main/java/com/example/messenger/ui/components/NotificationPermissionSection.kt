package com.example.messenger.ui.components

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.messenger.background.ChatSyncNotifications
import com.example.messenger.ui.theme.AppTheme
import android.content.Context
import androidx.compose.runtime.LaunchedEffect

@Composable
fun NotificationPermissionSection() {
    val activity = LocalActivity.current ?: return

    val preferences = remember(activity) {
        activity.getSharedPreferences(
            "notification_preferences",
            Context.MODE_PRIVATE
        )
    }

    var showWelcomeDialog by rememberSaveable {
        mutableStateOf(false)
    }

    LaunchedEffect(Unit) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            !preferences.getBoolean("notification_prompt_shown", false)
        ) {
            val granted = ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

            showWelcomeDialog = !granted

            preferences.edit()
                .putBoolean("notification_prompt_shown", true)
                .apply()
        }
    }

    val notificationManager = remember(activity) {
        activity.getSystemService(NotificationManager::class.java)
    }

    var permissionGranted by remember { mutableStateOf(false) }
    var notificationsEnabled by remember { mutableStateOf(false) }
    var channelEnabled by remember { mutableStateOf(true) }

    var lastRequestDenied by rememberSaveable {
        mutableStateOf(false)
    }

    var showRationale by rememberSaveable {
        mutableStateOf(false)
    }

    fun refreshPermissionState() {
        permissionGranted =
            Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(
                        activity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED

        notificationsEnabled =
            NotificationManagerCompat.from(activity)
                .areNotificationsEnabled()

        val channel = notificationManager.getNotificationChannel(
            ChatSyncNotifications.CHANNEL_ID
        )

        channelEnabled =
            channel == null ||
                    channel.importance != NotificationManager.IMPORTANCE_NONE

        if (permissionGranted) {
            lastRequestDenied = false
            showRationale = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        lastRequestDenied = !granted
        refreshPermissionState()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshPermissionState()
    }

    fun openNotificationSettings() {
        val intent = Intent(
            Settings.ACTION_APP_NOTIFICATION_SETTINGS
        ).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        }

        activity.startActivity(intent)
    }

    fun openChannelSettings() {
        val intent = Intent(
            Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
        ).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            putExtra(
                Settings.EXTRA_CHANNEL_ID,
                ChatSyncNotifications.CHANNEL_ID
            )
        }

        activity.startActivity(intent)
    }

    when {
        !permissionGranted && Build.VERSION.SDK_INT >= 33 -> {
            val canExplain =
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )

            Text(
                text = if (lastRequestDenied) {
                    "Уведомления запрещены. Результат синхронизации " +
                            "будет доступен в приложении."
                } else {
                    "Включите уведомления, чтобы узнать " +
                            "о завершении синхронизации."
                },
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.textColor
            )

            TextButton(
                onClick = {
                    refreshPermissionState()

                    if (!permissionGranted) {
                        when {
                            ActivityCompat
                                .shouldShowRequestPermissionRationale(
                                    activity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) -> showRationale = true

                            lastRequestDenied ->
                                openNotificationSettings()

                            else -> permissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        }
                    }
                }
            ) {
                Text(
                    if (lastRequestDenied && !canExplain) {
                        "Открыть настройки"
                    } else {
                        "Разрешить уведомления"
                    }
                )
            }
        }

        !notificationsEnabled -> {
            Text(
                text = "Уведомления приложения отключены",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.textColor
            )

            TextButton(onClick = ::openNotificationSettings) {
                Text("Открыть настройки")
            }
        }

        !channelEnabled -> {
            Text(
                text = "Уведомления синхронизации отключены",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.textColor
            )

            TextButton(onClick = ::openChannelSettings) {
                Text("Настроить канал")
            }
        }

        else -> {
            Text(
                text = "Уведомления включены",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.textColor
            )
        }
    }

    if (
        showWelcomeDialog &&
        !permissionGranted &&
        Build.VERSION.SDK_INT >= 33
    ) {
        AlertDialog(
            onDismissRequest = {
                showWelcomeDialog = false
            },
            title = {
                Text("Включить уведомления?")
            },
            text = {
                Text(
                    "Получайте уведомления о завершении " +
                            "фоновой синхронизации чатов, даже когда " +
                            "приложение свёрнуто."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWelcomeDialog = false

                        permissionLauncher.launch(
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    }
                ) {
                    Text("Включить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showWelcomeDialog = false
                    }
                ) {
                    Text("Не сейчас")
                }
            }
        )
    }

    if (showRationale && Build.VERSION.SDK_INT >= 33) {
        AlertDialog(
            onDismissRequest = {
                showRationale = false
            },
            title = {
                Text("Зачем нужны уведомления?")
            },
            text = {
                Text(
                    "Мы сообщим о завершении фоновой " +
                            "синхронизации чатов, даже если приложение " +
                            "свёрнуто. Без уведомлений синхронизация " +
                            "тоже будет работать."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRationale = false
                        permissionLauncher.launch(
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    }
                ) {
                    Text("Продолжить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRationale = false
                    }
                ) {
                    Text("Не сейчас")
                }
            }
        )
    }
}