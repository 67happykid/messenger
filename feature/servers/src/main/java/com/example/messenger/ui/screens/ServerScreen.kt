package com.example.messenger.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.messenger.domain.server.ChannelType
import com.example.messenger.ui.server.ServerAction
import com.example.messenger.domain.server.ServerChannel
import com.example.messenger.ui.server.SyncState
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.example.messenger.domain.server.ServerInfo
import com.example.messenger.ui.server.ServerLoadIssue
import com.example.messenger.domain.server.ServerMember
import com.example.messenger.domain.server.ServerRole
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.messenger.ui.server.ServerListUiState
import com.example.messenger.ui.server.ServerUiState
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.theme.MessengerTheme
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun ServerScreen(
    state: ServerUiState,
    serverListState: ServerListUiState,
    query: String,
    sortByName: Boolean,
    onQueryChange: (String) -> Unit,
    onSortByNameChange: (Boolean) -> Unit,
    onRetryLoading: () -> Unit,
    onCancelSync: () -> Unit,
    onLoadMore: () -> Unit,
    sync: SyncState,
    inviteToken: String?,
    onAction: (ServerAction) -> Unit,
    onSettingsClick: (Int) -> Unit,
    onAppSettingsClick: () -> Unit = {}
) {
    val selectedServer = state.selectedServer
    val selectedChannel = state.selectedChannel
    val closeChannel = { onAction(ServerAction.CloseChannel) }
    val closeServer = { onAction(ServerAction.CloseServer) }

    BackHandler(enabled = selectedServer != null) {
        if (selectedChannel != null) closeChannel() else closeServer()
    }

    val channelPanel: (@Composable (Boolean, String) -> Unit)? =
        when {
            selectedServer == null -> null
            else -> { serverPanelExpanded, searchQuery ->
                if (selectedChannel != null && !serverPanelExpanded) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextChannelHeader(channelName = selectedChannel.name, onBack = closeChannel)
                        TextChannelMessages(
                            serverName = selectedServer.name,
                            channelName = selectedChannel.name,
                            modifier = Modifier.weight(1f)
                        )
                        TextChannelComposer(
                            value = state.messageDraft,
                            onValueChange = { onAction(ServerAction.DraftChanged(it)) }
                        )
                    }
                } else {
                    ChannelList(
                        server = selectedServer,
                        channels = selectedServer.channels.filter { channel ->
                            channel.name.contains(searchQuery.trim(), ignoreCase = true)
                        },
                        expanded = serverPanelExpanded,
                        membersOpen = state.isMembersOpen,
                        onMembersExpandedChange = { onAction(ServerAction.MembersOpen(it)) },
                        onSelectChannel = { onAction(ServerAction.SelectChannel(it)) },
                        onSettingsClick = onSettingsClick,
                        onCloseServer = closeServer,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

    MainScreen(
        inviteToken = inviteToken,
        onSettingsClick = onAppSettingsClick,
        serverPanel = { expanded, expand, collapse ->
            ServerListPanel(
                state = serverListState,
                expanded = expanded,
                onExpand = expand,
                query = query,
                sortByName = sortByName,
                onQueryChange = onQueryChange,
                onSortByNameChange = onSortByNameChange,
                onRetryLoading = onRetryLoading,
                onCancelSync = onCancelSync,
                onLoadMore = onLoadMore,
                sync = sync,
                onSelect = { serverId ->
                    onAction(ServerAction.SelectServer(serverId))
                    collapse()
                }
            )
        },
        channelPanel = channelPanel
    )
}

@Composable
private fun MembersButton(
    server: ServerInfo,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    val configuration = LocalConfiguration.current
    val menuWidth = minOf(280.dp, (configuration.screenWidthDp.dp - 32.dp).coerceAtLeast(160.dp))
    val listHeight = minOf(260.dp, (configuration.screenHeightDp.dp - 180.dp).coerceAtLeast(96.dp))

    Box {
        Text(
            text = "Участники · ${server.memberCount}",
            color = AppTheme.colors.textColor,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .clickable { onExpandedChange(true) }
                .padding(vertical = 8.dp)
        )

        if (expanded) {
            val offset = with(LocalDensity.current) { IntOffset(0, 40.dp.roundToPx()) }
            Popup(
                alignment = Alignment.TopStart,
                offset = offset,
                onDismissRequest = { onExpandedChange(false) },
                properties = PopupProperties(focusable = true)
            ) {
                Surface(
                    modifier = Modifier.width(menuWidth),
                    shape = RoundedCornerShape(12.dp),
                    color = AppTheme.colors.layoutBackground,
                    shadowElevation = 8.dp
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Участники · ${server.memberCount}",
                            color = AppTheme.colors.textColor,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = listHeight),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(server.members, key = { it.id }) { member -> MemberPreviewRow(member) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberPreviewRow(member: ServerMember) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AppTheme.colors.chatBackground)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF5865F2)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "M${member.id}",
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.name,
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when (member.role) {
                    ServerRole.OWNER -> "Владелец"
                    ServerRole.ADMIN -> "Администратор"
                    ServerRole.MEMBER -> "Участник"
                },
                color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun ServerListPanel(
    state: ServerListUiState,
    expanded: Boolean,
    onExpand: () -> Unit,
    query: String,
    sortByName: Boolean,
    onQueryChange: (String) -> Unit,
    onSortByNameChange: (Boolean) -> Unit,
    onRetryLoading: () -> Unit,
    onCancelSync: () -> Unit,
    onLoadMore: () -> Unit,
    sync: SyncState,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (expanded) {
            Column(modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text("Поиск серверов") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilterChip(
                    selected = sortByName,
                    onClick = { onSortByNameChange(!sortByName) },
                    label = { Text("По названию") }
                )
            }
        } else {
            IconButton(onClick = onExpand, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Открыть поиск серверов",
                    tint = AppTheme.colors.textColor
                )
            }
        }

        if (sync.refreshing || (state !is ServerListUiState.Error && state != ServerListUiState.Loading)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (expanded) {
                    val time = sync.updatedAt?.takeIf { it > 0 }?.let {
                        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))
                    }
                    Text(
                        text = listOfNotNull(
                            sync.issue?.message,
                            if (sync.stale) "Данные могут быть устаревшими" else null,
                            if (sync.refreshing) sync.progress else time?.let { "Обновлено $it" }
                        ).joinToString("\n"),
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.textColor
                    )
                }
                if (sync.refreshing) {
                    if (expanded) {
                        CircularProgressIndicator(Modifier.size(18.dp))
                        TextButton(onClick = onCancelSync) { Text("Отменить") }
                    } else {
                        IconButton(onClick = onCancelSync) {
                            Icon(Icons.Default.Close, "Отменить синхронизацию")
                        }
                    }
                } else {
                    IconButton(onClick = onRetryLoading) {
                        Icon(
                            Icons.Default.Refresh, sync.issue?.let { "${it.message}. ${it.action}" } ?: "Обновить серверы",
                            tint = if (sync.stale) MaterialTheme.colorScheme.error else AppTheme.colors.textColor
                        )
                    }
                }
            }
        }
        when (state) {
            is ServerListUiState.Content -> ServerList(state, expanded, onSelect, onLoadMore)
            ServerListUiState.Loading -> ServerProgress()
            ServerListUiState.Empty -> ServerListMessage("Нет серверов")
            ServerListUiState.EmptySearch -> ServerListMessage(
                if (expanded) "Серверы не найдены" else "Нет совпадений"
            )
            is ServerListUiState.Error -> ServerIssueContent(state.issue, expanded, onRetryLoading)
        }
    }
}

@Composable
private fun ServerProgress() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ServerIssueContent(issue: ServerLoadIssue, expanded: Boolean, onAction: () -> Unit) {
    val enabled by produceState(
        initialValue = issue.retryAt?.isAfter(Instant.now()) != true,
        key1 = issue.retryAt
    ) {
        val deadline = issue.retryAt
        value = deadline?.isAfter(Instant.now()) != true
        while (!value && deadline != null) {
            delay(Duration.between(Instant.now(), deadline).coerceIn(
                Duration.ofMillis(1), Duration.ofSeconds(1)
            ).toMillis())
            value = !deadline.isAfter(Instant.now())
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (expanded) {
            ServerListMessage(issue.message)
            TextButton(onClick = onAction, enabled = enabled) { Text(issue.action) }
        } else {
            IconButton(onClick = onAction, enabled = enabled) {
                Icon(Icons.Default.Refresh, contentDescription = "${issue.message}. ${issue.action}")
            }
        }
    }
}

@Composable
private fun ServerListMessage(message: String) {
    Text(
        text = message,
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = AppTheme.colors.textColor
    )
}

@Composable
private fun ServerList(
    state: ServerListUiState.Content,
    expanded: Boolean,
    onSelect: (Int) -> Unit,
    onLoadMore: () -> Unit
) {
    val listState = rememberLazyListState()
    if (state.hasMore) {
        LaunchedEffect(listState, state.servers.size) {
            snapshotFlow {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                listState.canScrollBackward && lastVisible >= state.servers.lastIndex
            }.collect { atEnd -> if (atEnd) onLoadMore() }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(state.servers, key = { it.id }) { server ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppTheme.colors.chatBackground)
                    .clickable { onSelect(server.id) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ServerListAvatar(server)

                if (expanded) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = server.name,
                            color = AppTheme.colors.textColor,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Участники · ${server.memberCount}",
                            color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (state.hasMore) {
            item(key = "more-servers") {
                when {
                    expanded -> TextButton(onClick = onLoadMore) { Text("Загрузить ещё") }
                    else -> IconButton(onClick = onLoadMore) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Показать ещё серверы")
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerListAvatar(server: ServerInfo) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(initialValue = null, server.avatarUri) {
        value = withContext(Dispatchers.IO) {
            server.avatarUri?.let { address ->
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(address))?.use {
                        BitmapFactory.decodeStream(it)
                    }
                }.getOrNull()
            }
        }
    }

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (server.id % 2 == 1) Color(0xFF5865F2) else Color(0xFF57F287)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(
                bitmap = image!!.asImageBitmap(),
                contentDescription = "Аватар ${server.name}",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = server.name.take(2).uppercase(),
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ChannelList(
    server: ServerInfo,
    channels: List<ServerChannel>,
    expanded: Boolean,
    membersOpen: Boolean,
    onMembersExpandedChange: (Boolean) -> Unit,
    onSelectChannel: (Int) -> Unit,
    onSettingsClick: (Int) -> Unit,
    onCloseServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(AppTheme.colors.layoutBackground)
    ) {
        if (!expanded) {
            ChannelListHeader(
                server = server,
                onSettingsClick = onSettingsClick,
                onCloseServer = onCloseServer,
                membersOpen = membersOpen,
                onMembersExpandedChange = onMembersExpandedChange
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (channels.isEmpty() && !expanded) {
                item {
                    Text(
                        text = "Каналы не найдены",
                        color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            channels.groupBy { it.category }.forEach { (category, group) ->
                if (!expanded) {
                    item(key = "section-$category") {
                        Text(
                            text = category,
                            color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                items(group, key = { it.id }) { channel ->
                    ChannelListRow(
                        channel = channel,
                        expanded = expanded,
                        onClick = { onSelectChannel(channel.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelListHeader(
    server: ServerInfo,
    onSettingsClick: (Int) -> Unit,
    onCloseServer: () -> Unit,
    membersOpen: Boolean,
    onMembersExpandedChange: (Boolean) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = server.name,
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = {
                    val inviteLink = "messenger-demo://server/${server.id}"
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, inviteLink)
                    }
                    context.startActivity(
                        Intent.createChooser(shareIntent, "Поделиться сервером")
                    )
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Поделиться сервером",
                    tint = AppTheme.colors.textColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = { onSettingsClick(server.id) },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Настройки сервера",
                    tint = AppTheme.colors.textColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCloseServer, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Вернуться к личным чатам",
                    tint = AppTheme.colors.textColor
                )
            }
            MembersButton(
                server = server,
                expanded = membersOpen,
                onExpandedChange = onMembersExpandedChange
            )
        }
    }
}

@Composable
private fun ChannelListRow(
    channel: ServerChannel,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val isVoice = channel.type == ChannelType.VOICE

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppTheme.colors.chatBackground)
            .clickable(enabled = !isVoice, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isVoice) Color(0xFF57F287) else Color(0xFF5865F2)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isVoice) Icons.Default.VolumeUp else Icons.Default.Tag,
                contentDescription = if (isVoice) "Голосовой канал" else "Текстовый канал",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }

        if (!expanded) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = AppTheme.colors.textColor,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isVoice) "Голосовой канал" else "Текстовый канал",
                    color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TextChannelHeader(channelName: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppTheme.colors.layoutBackground)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Вернуться к каналам",
                tint = AppTheme.colors.textColor,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = "# $channelName",
            color = AppTheme.colors.textColor,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = {}, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Поиск по сообщениям (макет)",
                tint = AppTheme.colors.textColor,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun TextChannelMessages(
    serverName: String,
    channelName: String,
    modifier: Modifier = Modifier
) {
    val messages = sampleChannelMessages()

    LazyColumn(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AppTheme.colors.layoutBackground),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "intro") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "# $channelName",
                    color = AppTheme.colors.textColor,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Начало текстового канала на сервере $serverName",
                    color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        items(messages, key = { it.id }) { message ->
            MessageRow(message)
        }
    }
}

@Composable
private fun MessageRow(message: SampleChatMessage) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppTheme.colors.chatBackground)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(message.avatarColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message.author.take(1).uppercase(),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = message.author,
                    color = AppTheme.colors.textColor,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = message.time,
                    color = AppTheme.colors.textColor.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Text(
                text = message.text,
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun TextChannelComposer(
    value: String,
    onValueChange: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppTheme.colors.layoutBackground)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(onClick = {}, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.Default.AttachFile,
                contentDescription = "Прикрепить фото или видео (макет)",
                tint = AppTheme.colors.textColor,
                modifier = Modifier.size(24.dp)
            )
        }

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = AppTheme.colors.textColor, fontSize = 14.sp),
            maxLines = 4,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AppTheme.colors.searchField)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            decorationBox = { textField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = "Написать сообщение...",
                            color = AppTheme.colors.textColor.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    textField()
                }
            }
        )

        IconButton(
            onClick = {},
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0xFF5865F2))
        ) {
            Icon(
                imageVector = Icons.Default.Send,
                contentDescription = "Отправить сообщение (макет)",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private data class SampleChatMessage(
    val id: Int,
    val author: String,
    val time: String,
    val text: String,
    val avatarColor: Color
)

private fun sampleChannelMessages(): List<SampleChatMessage> = listOf(
    SampleChatMessage(
        id = 1,
        author = "Alexey",
        time = "12:50",
        text = "Заходит однажды в бар улитка и говорит:\n" +
            "— Можно виски с колой?\n" +
            "— Простите, но мы не обслуживаем улиток.\n" +
            "И бармен вышвырнул её за дверь.\n" +
            "Через неделю заходит опять эта улитка и спрашивает:\n" +
            "— Ну и нафига ты это сделал?!\n",
        avatarColor = Color(0xFFEB459E)
    ),
    SampleChatMessage(
        id = 2,
        author = "Ivan",
        time = "12:51",
        text = "Приемлемо",
        avatarColor = Color(0xFFEB459E)
    ),
    SampleChatMessage(
        id = 3,
        author = "Nikita",
        time = "20:41",
        text = "АХАХАХАХАХАХАХА",
        avatarColor = Color(0xFFEB459E)
    )
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ServerScreenPreview() {
    MessengerTheme(dynamicColor = false) {
        val server = ServerInfo(
            id = 1,
            name = "Server Community 1",
            channels = listOf(ServerChannel(100, "general", ChannelType.TEXT, "ТЕКСТОВЫЕ КАНАЛЫ")),
            members = emptyList()
        )
        ServerScreen(
            state = ServerUiState(servers = listOf(server), selectedServerId = server.id),
            serverListState = ServerListUiState.Content(listOf(server)),
            query = "",
            sortByName = false,
            onQueryChange = {},
            onSortByNameChange = {},
            onRetryLoading = {},
            onCancelSync = {},
            onLoadMore = {},
            sync = SyncState(),
            inviteToken = null,
            onAction = {},
            onSettingsClick = {}
        )
    }
}
