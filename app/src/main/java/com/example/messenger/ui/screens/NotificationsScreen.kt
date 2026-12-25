package com.example.messenger.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.messenger.background.CHANNEL
import com.example.messenger.data.settings.NotificationOption
import com.example.messenger.data.settings.NotificationSettings
import com.example.messenger.ui.theme.MessengerTheme

@Composable
fun NotificationsScreen(
    settings: NotificationSettings,
    onOptionChange: (NotificationOption, Boolean) -> Unit,
    onBackClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад"
                    )
                }

                Text(
                    text = "Уведомления",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MessageNotificationSwitch(settings.messages) {
                    onOptionChange(NotificationOption.MESSAGES, it)
                }

                SettingsSwitchRow(
                    title = "Упоминания",
                    description = "Уведомлять, когда вас упоминают в канале.",
                    checked = settings.mentions,
                    onCheckedChange = {
                        onOptionChange(NotificationOption.MENTIONS, it)
                    }
                )

                SettingsSwitchRow(
                    title = "Входящие звонки",
                    description = "Показывать уведомления о входящих звонках.",
                    checked = settings.calls,
                    onCheckedChange = {
                        onOptionChange(NotificationOption.CALLS, it)
                    }
                )

                SettingsSwitchRow(
                    title = "Предпросмотр сообщений",
                    description = "Показывать текст сообщения в уведомлении.",
                    checked = settings.showPreview,
                    onCheckedChange = {
                        onOptionChange(NotificationOption.SHOW_PREVIEW, it)
                    }
                )
            }
        }
    }
}

private fun Context.notificationAccess(): NotificationAccess {
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return NotificationAccess.REQUEST

    val manager = getSystemService(NotificationManager::class.java)
    if (manager == null || !manager.areNotificationsEnabled()) return NotificationAccess.APP_BLOCKED
    val channel = manager.getNotificationChannel(CHANNEL)
    if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return NotificationAccess.CHANNEL_BLOCKED
    return NotificationAccess.ALLOWED
}

@Composable
private fun MessageNotificationSwitch(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    if (LocalInspectionMode.current) {
        SettingsSwitchRow("Личные сообщения", "Уведомлять о новых сообщениях в личных чатах.", enabled, onChange)
        return
    }

    var access by remember(context) { mutableStateOf(context.notificationAccess()) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = context.notificationAccess()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        access = context.notificationAccess()
        showSettings = !granted
        if (granted && access == NotificationAccess.ALLOWED) onChange(true)
    }
    val systemSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        access = context.notificationAccess()
        if (access == NotificationAccess.ALLOWED) onChange(true)
    }

    fun openSettings() {
        val intent = if (access == NotificationAccess.CHANNEL_BLOCKED) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        try {
            systemSettings.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Откройте настройки уведомлений приложения в Android", Toast.LENGTH_LONG).show()
        }
    }

    SettingsSwitchRow(
        title = "Личные сообщения",
        description = when (access) {
            NotificationAccess.ALLOWED -> "Уведомлять о новых сообщениях в личных чатах."
            NotificationAccess.REQUEST -> if (showSettings) {
                "Разрешение не получено. Можно повторить запрос или открыть настройки Android."
            } else {
                "Для уведомлений о личных сообщениях нужно разрешение Android."
            }
            NotificationAccess.APP_BLOCKED -> "Уведомления приложения отключены в Android."
            NotificationAccess.CHANNEL_BLOCKED -> "Канал «Личные сообщения» отключён в Android."
        },
        checked = enabled && access == NotificationAccess.ALLOWED,
        onCheckedChange = { checked ->
            access = context.notificationAccess()
            when {
                !checked -> onChange(false)
                access == NotificationAccess.ALLOWED -> onChange(true)
                access == NotificationAccess.REQUEST && Build.VERSION.SDK_INT >= 33 ->
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> openSettings()
            }
        }
    )

    if (showSettings && access == NotificationAccess.REQUEST) {
        TextButton(onClick = { openSettings() }) {
            Text("Открыть настройки Android")
        }
    }
}
private enum class NotificationAccess { ALLOWED, REQUEST, APP_BLOCKED, CHANNEL_BLOCKED }

@Preview(name = "Уведомления - светлая тема", showBackground = true)
@Preview(
    name = "Уведомления - тёмная тема",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun NotificationsScreenPreview() {
    MessengerTheme(dynamicColor = false) {
        NotificationsScreen(
            settings = NotificationSettings(),
            onOptionChange = { _, _ -> },
            onBackClick = {}
        )
    }
}