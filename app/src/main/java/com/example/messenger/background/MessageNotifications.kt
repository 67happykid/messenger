package com.example.messenger.background

import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext
import com.example.messenger.di.MessageScope
import android.Manifest
import android.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.messenger.MainActivity
import com.example.messenger.data.local.dao.MessageDao
import com.example.messenger.data.local.entity.NoticeLine
import com.example.messenger.data.settings.SettingsRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val OPEN_CHAT = "com.example.messenger.OPEN_CHAT"
internal const val REPLY = "com.example.messenger.REPLY"
internal const val DISMISS = "com.example.messenger.DISMISS"
internal const val REPLY_TEXT = "reply"
internal const val LAST_ID = "lastMessage"
internal const val CHANNEL = "private_messages"

@Singleton
class MessageNotifications @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: MessageDao,
    scheduler: MessageSyncScheduler,
    private val settings: SettingsRepo,
    @MessageScope private val scope: CoroutineScope
) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(NotificationManager::class.java)!!
    private val profile = scheduler.profile
    private val lock = Mutex()

    @Volatile
    var visibleChat: Int? = null
        private set

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Личные сообщения", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun setVisible(chatId: Int, visible: Boolean) {
        if (visible) {
            visibleChat = chatId
            scope.launch { clear(chatId) }
            manager.cancel(profile, chatId)
        } else if (visibleChat == chatId) {
            visibleChat = null
        }
    }

    suspend fun clear(chatId: Int, throughId: String? = null) = lock.withLock {
        if (throughId == null) {
            dao.clearNotices(chatId)
        } else {
            dao.clearThrough(chatId, throughId)
        }
        if (dao.notices(chatId).isEmpty()) manager.cancel(profile, chatId)
    }

    suspend fun publishOutstanding() {
        for (chatId in dao.changedChats()) publish(chatId)
    }

    suspend fun publish(chatId: Int) = lock.withLock {
        val lines = dao.notices(chatId)
        if (lines.isEmpty()) {
            manager.cancel(profile, chatId)
            return@withLock
        }
        if (lines.none { !it.posted }) return@withLock
        val options = settings.settings.first().notifications
        val permitted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            app, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (visibleChat == chatId || !options.messages || !permitted || !manager.areNotificationsEnabled()) {
            dao.clearNotices(chatId)
            manager.cancel(profile, chatId)
            return@withLock
        }
        val notification = build(chatId, lines, options.showPreview)
        try {
            manager.notify(profile, chatId, notification.build())
        } catch (_: SecurityException) {
            return@withLock
        }
        if (visibleChat == chatId) manager.cancel(profile, chatId)
        lines.filterNot { it.posted }.chunked(500).forEach { batch ->
            dao.posted(chatId, batch.map { it.id })
        }
    }

    private fun build(chatId: Int, lines: List<NoticeLine>, preview: Boolean): NotificationCompat.Builder {
        val latest = lines.last()
        val open = Intent(app, MainActivity::class.java)
            .setAction(OPEN_CHAT)
            .putExtra(CHAT_ID, chatId)
            .putExtra(PROFILE, profile)
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val reply = NotificationCompat.Action.Builder(
            R.drawable.ic_menu_send, "Ответить", broadcast(chatId, latest.id, REPLY)
        ).addRemoteInput(RemoteInput.Builder(REPLY_TEXT).setLabel("Сообщение").build()).build()

        val builder = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.stat_notify_chat)
            .setContentTitle(latest.title)
            .setContentText(if (preview) latest.text.take(160) else "Новые сообщения")
            .setNumber(lines.size)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, chatId, open, immutable))
            .setDeleteIntent(broadcast(chatId, latest.id, DISMISS))
            .addAction(reply)

        if (preview) {
            val expanded = NotificationCompat.InboxStyle().setBigContentTitle(latest.title)
            lines.takeLast(6).forEach { expanded.addLine(it.text.take(256)) }
            expanded.setSummaryText("Новых сообщений: ${lines.size}")
            builder.setStyle(expanded)
        }
        return builder
    }

    private fun broadcast(chatId: Int, id: String, action: String): PendingIntent {
        val intent = Intent(app, MessageReplyReceiver::class.java)
            .setAction(action)
            .setData(Uri.Builder().scheme("messenger-inbox").authority(profile)
                .appendPath(chatId.toString()).appendPath(id).build())
            .putExtra(CHAT_ID, chatId)
            .putExtra(LAST_ID, id)
            .putExtra(PROFILE, profile)
        val flags = when {
            action == DISMISS -> PendingIntent.FLAG_IMMUTABLE
            Build.VERSION.SDK_INT >= 31 -> PendingIntent.FLAG_MUTABLE
            else -> 0
        }
        return PendingIntent.getBroadcast(app, chatId, intent, flags or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
