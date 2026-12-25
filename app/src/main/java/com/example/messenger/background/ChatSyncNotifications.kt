package com.example.messenger.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.messenger.MainActivity

object ChatSyncNotifications {

    fun showResult(
        context: Context,
        operationId: String,
        success: Boolean,
        message: String
    ) {
        try {
            val manager = context.getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Синхронизация чатов",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Результаты фонового обновления чатов"
                }
            )

            if (
                Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val notifications = NotificationManagerCompat.from(context)

            if (!notifications.areNotificationsEnabled()) return

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

            val openApp = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(
                context,
                CHANNEL_ID
            )
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(
                    if (success) {
                        "Синхронизация завершена"
                    } else {
                        "Синхронизация не выполнена"
                    }
                )
                .setContentText(message)
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(message)
                )
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()

            notifications.notify(
                operationId,
                NOTIFICATION_ID,
                notification
            )
        } catch (exception: SecurityException) {
            Log.w(
                "ChatSyncNotifications",
                "Уведомление не разрешено",
                exception
            )
        }
    }

    internal const val CHANNEL_ID = "chat_sync_results"
    private const val NOTIFICATION_ID = 1001
}