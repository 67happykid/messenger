package com.example.messenger.ui.screens

import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.messenger.MessengerApplication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import com.example.messenger.domain.NetworkError
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.style.TextAlign
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.viewmodel.PrivateMessagesViewModel

private const val HISTORY_PREFETCH_DISTANCE = 10

@Composable
fun PrivateMessagesScreen(
    viewModel: PrivateMessagesViewModel,
    onSettingsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    onCallClick: () -> Unit = {},
    onVideocallClick: () -> Unit = {},
    chatTitle: String = "User Nickname",
    onBackClick: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val notifications = (LocalContext.current.applicationContext as MessengerApplication)
        .container.messageNotifications
    LifecycleStartEffect(viewModel) {
        viewModel.visible = true
        notifications.setVisible(viewModel.chatId, true)
        onStopOrDispose {
            viewModel.visible = false
            notifications.setVisible(viewModel.chatId, false)
        }
    }
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val isSearching = state.searchQuery.isNotBlank()
    val displayedMessages = if (isSearching) state.searchResults else state.messages

    LaunchedEffect(listState, viewModel) {
        snapshotFlow {
            val messageCount = state.messages.size
            val layout = listState.layoutInfo
            val atOldestMessage =
                state.searchQuery.isBlank() && !state.isRefreshing && state.hasMoreMessages && !state.isLoadingMessages && !state.loadFailed &&
                        messageCount > 0 && layout.totalItemsCount == messageCount &&
                        layout.visibleItemsInfo.any {
                            messageCount - 1 - it.index <= HISTORY_PREFETCH_DISTANCE
                        }
            if (atOldestMessage) messageCount else null
        }.collect { countAtTop ->
            if (countAtTop != null) viewModel.loadMoreMessages()
        }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppTheme.colors.mainBackground)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .height(108.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppTheme.colors.layoutBackground),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад к списку чатов",
                            tint = AppTheme.colors.textColor
                        )
                    }
                    Text(
                        text = chatTitle,
                        color = AppTheme.colors.textColor,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    )
                    val ctx = LocalContext.current
                    Box(
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFD32F2F))
                            .clickable {
                                Toast.makeText(
                                    ctx, "Вас могнули... ?:)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .width(160.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(AppTheme.colors.searchField),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .size(16.dp)
                        )
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = AppTheme.colors.textColor,
                            ),
                            modifier = Modifier.weight(1f),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (state.searchQuery.isEmpty()) {
                                        Text(
                                            "Search",
                                            color = AppTheme.colors.textColor,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateSearchQuery("") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Очистить поиск",
                                    tint = AppTheme.colors.textColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))
                    IconButton (
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AppTheme.colors.layoutBackground),
                        onClick = onCallClick
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton (
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AppTheme.colors.layoutBackground),
                        onClick = onVideocallClick
                    ) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .size(24.dp)
                        )
                    }
                    IconButton(
                        enabled = !state.isRefreshing,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AppTheme.colors.layoutBackground),
                        onClick = viewModel::refreshMessages
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    val ctx = LocalContext.current
                    IconButton(
                        onClick = {
                            Toast.makeText(
                                ctx, "Вас могнули... ?:)",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .size(24.dp)
                        )
                    }
                }
            }
            if (state.pendingIds.isNotEmpty() || state.failedIds.isNotEmpty()) {
                Text(
                    text = buildList {
                        if (state.pendingIds.isNotEmpty()) add("Осталось отправить: ${state.pendingIds.size}")
                        if (state.failedIds.isNotEmpty()) add("Не отправлено: ${state.failedIds.size}")
                    }.joinToString(" · "),
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppTheme.colors.layoutBackground)
                        .padding(vertical = 8.dp),
                    textAlign = TextAlign.Center,
                    color = AppTheme.colors.textColor
                )
            }
            val lastSync = state.lastSyncMillis
            val cacheStale = lastSync != null &&
                    System.currentTimeMillis() - lastSync >= PrivateMessagesViewModel.CACHE_TTL_MS
            val offline = state.syncError.isConnectionProblem()
            if (offline && lastSync == null && state.messages.isEmpty()) {
                Text("Нет сети, история ещё не загружена", color = AppTheme.colors.textColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppTheme.colors.layoutBackground)
                        .padding(vertical = 8.dp)
                )
            } else if (offline || cacheStale) {
                Text("История переписки могла устареть", color = AppTheme.colors.textColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppTheme.colors.layoutBackground)
                        .padding(vertical = 8.dp)
                )
            }
            val retry = when {
                isSearching && state.searchError.isConnectionProblem() -> viewModel::retrySearch
                !isSearching && state.loadError.isConnectionProblem() -> viewModel::loadMoreMessages
                offline -> viewModel::refreshMessages
                else -> null
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppTheme.colors.layoutBackground)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = if (isSearching) searchListState else listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
                ) {
                    items(displayedMessages.asReversed(), key = { it.id }) { message ->
                        var menu by remember(message.id) { mutableStateOf(false) }
                        val canCancel = message.id in state.cancellableIds
                        val canRetry = message.id in state.failedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(36.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    enabled = canCancel || canRetry,
                                    onLongClick = { menu = true },
                                    onClick = {}
                                )
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (message.isFromMe) {
                                Box(
                                    modifier = Modifier
                                        .width(50.dp)
                                )
                            }
                            val query = state.submittedSearchQuery
                            val ind = message.text.indexOf(query, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (message.isFromMe)
                                            AppTheme.colors.foundMessBackground
                                        else
                                            AppTheme.colors.messageBackground
                                    )
                            )
                            {
                                if (menu && (canCancel || canRetry)) {
                                    DropdownMenu(expanded = true, onDismissRequest = { menu = false }) {
                                        if (canRetry) {
                                            DropdownMenuItem(text = { Text("Повторить отправку") }, onClick = {
                                                menu = false
                                                viewModel.retrySend(message.id)
                                            })
                                        }
                                        if (canCancel) {
                                            DropdownMenuItem(text = { Text("Отменить отправку") }, onClick = {
                                                menu = false
                                                viewModel.cancelSend(message.id)
                                            })
                                        }
                                    }
                                }
                                Text(
                                    text = buildAnnotatedString {
                                        if (query.isNotEmpty() && ind != -1 && isSearching) {
                                            append(message.text.subSequence(0, ind))
                                            withStyle(
                                                SpanStyle(
                                                    background = Color.Yellow,
                                                    color = Color.Black
                                                )
                                            ) {
                                                append(
                                                    message.text.subSequence(
                                                        ind,
                                                        ind + query.length
                                                    )
                                                )
                                            }
                                            append(
                                                message.text.subSequence(
                                                    ind + query.length,
                                                    message.text.length
                                                )
                                            )
                                        } else
                                            append(message.text)
                                        if (message.id in state.pendingIds) append(" · (@)")
                                        if (message.id in state.failedIds) append(" · Не отправлено")
                                    },
                                    color = AppTheme.colors.textColor,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                )
                            }
                        }
                    }
                }
                if (retry != null && !state.isRefreshing && !state.isLoadingMessages) {
                    FilledTonalButton(
                        onClick = retry,
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) { Text("Повторить") }
                } else if (!isSearching && state.isLoadingMessages) {
                    Text(
                        text = "Загрузка сообщений…",
                        color = AppTheme.colors.textColor,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(8.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppTheme.colors.layoutBackground)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp, max = 120.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(AppTheme.colors.searchField)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Spacer(modifier = Modifier.width(4.dp))
                    BasicTextField(
                        value = state.messageQuery,
                        onValueChange = viewModel::updateMessageQuery,
                        textStyle = TextStyle(color = AppTheme.colors.textColor, fontSize = 13.sp),
                        modifier = Modifier
                            .fillMaxWidth(),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (state.messageQuery.isEmpty()) {
                                    Text(
                                        "Write message",
                                        color = AppTheme.colors.textColor,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 6
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF9999FF))
                        .clickable {
                            if (viewModel.sendMessage() && !isSearching) listState.requestScrollToItem(
                                0
                            )
                        }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Отправить сообщение",
                        tint = AppTheme.colors.textColor,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .size(24.dp)
                    )
                }
            }
        }
    }
}

private fun NetworkError?.isConnectionProblem(): Boolean =
    this == NetworkError.Connection || this == NetworkError.Timeout
