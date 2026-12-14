package com.example.messenger.ui.screens

import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import com.example.messenger.util.rememberNetworkStatus
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.example.messenger.R
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.theme.MessengerTheme
import com.example.messenger.ui.theme.chatBackground
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.style.TextAlign
import com.example.messenger.domain.ChatSummary
import com.example.messenger.ui.state.MainContentState
import com.example.messenger.ui.state.MainUiState
import com.example.messenger.ui.components.DraggableMainHeader
import androidx.compose.foundation.layout.imePadding
import com.example.messenger.domain.ChatSnapshot
import com.example.messenger.ui.state.MainResult
import com.example.messenger.ui.state.MainOperationState
import com.example.messenger.domain.NetworkError

@Composable
fun MainScreen(
    inviteToken: String?,
    onSettingsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    isChatListEmpty: Boolean = false,
    isChannelListEmpty: Boolean = false,
    onCreateChatClick: () -> Unit = {},
    onCreateChannelClick: () -> Unit = {},
    onChatClick: (Int) -> Unit = {},
    uiState: MainUiState = MainUiState(),
    onSearchQueryChange: (String) -> Unit = {},
    onOnlyFavoritesChange: (Boolean) -> Unit = {},
    onRetryClick: () -> Unit = {},
    onLoadMoreClick: () -> Unit = {},
    onReauthorizeClick: () -> Unit = {}
) {
    if (inviteToken != null) {
        //Обрабатываем переход по ссылке-приглашению в друзья
    }

    //Состояние, расширена ли область серверов (по умолчанию false)
    var isServersExpanded by rememberSaveable { mutableStateOf(false) }

    //Состояние, открыта ли область друзей
    var isFriendsOpen by rememberSaveable { mutableStateOf(false) }

    //Статус подключения к интернету
    val isConnected = if (LocalInspectionMode.current) {
        true
    } else {
        rememberNetworkStatus()
    }

    //Задний фон
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppTheme.colors.mainBackground)
    ) {
        //Верхняя область
        DraggableMainHeader(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            searchContent = {
                //Поле поиска
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(end = 36.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(AppTheme.colors.searchField)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    //Иконка поиска
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = AppTheme.colors.textColor,
                        modifier = Modifier
                            .size(16.dp)
                    )

                    //Поле поиска чатов
                    BasicTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = AppTheme.colors.textColor,
                            fontSize = 13.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth(),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (uiState.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search",
                                        color = AppTheme.colors.textColor,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            },
            actionsContent = {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    //Кнопка друзей
                    Box {
                        IconButton(
                            onClick = { isFriendsOpen = true },
                            modifier = Modifier
                                .size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.People,
                                contentDescription = "Friends",
                                tint = AppTheme.colors.textColor,
                                modifier = Modifier
                                    .size(24.dp)
                            )
                        }

                        //Выпадающее окно
                        DropdownMenu(
                            expanded = isFriendsOpen,
                            onDismissRequest = { isFriendsOpen = false },
                            modifier = Modifier
                                .width(280.dp)
                                .shadow(30.dp)
                                .background(AppTheme.colors.layoutBackground)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Friends",
                                    color = AppTheme.colors.textColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )

                                //Прокручиваемый список друзей
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(260.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    repeat(12) { index ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(46.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    MaterialTheme.colorScheme.chatBackground
                                                )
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
                                                    text = "F${index + 1}",
                                                    color = AppTheme.colors.textColor,
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = "Friend Name ${index + 1}",
                                                    color = AppTheme.colors.textColor,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (index % 2 == 0) {
                                                        "В сети"
                                                    } else {
                                                        "Был недавно"
                                                    },
                                                    color = if (index % 2 == 0) {
                                                        Color(0xFF57F287)
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface.copy(
                                                            alpha = 0.5f
                                                        )
                                                    },
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(2.dp))

                                //Кнопка добавления друзей
                                val context = LocalContext.current
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF5865F2))
                                        .clickable {
                                            isFriendsOpen = false
                                            val inviteLink =
                                                "messenger://messenger.app/invite?token=${System.currentTimeMillis()}&expires=1h"
                                            val sendIntent = Intent().apply {
                                                action = Intent.ACTION_SEND
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Привет! Добавь меня в друзья. Ссылка действительна 1 час:\n$inviteLink"
                                                )
                                                type = "text/plain"
                                            }
                                            val shareIntent = Intent.createChooser(
                                                sendIntent,
                                                "Пригласить друга через"
                                            )
                                            context.startActivity(shareIntent)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonAdd,
                                            contentDescription = "Add Friend",
                                            tint = AppTheme.colors.textColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.add_friend),
                                            color = AppTheme.colors.textColor,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    //Иконка сети
                    /*IconButton(
                        onClick = { isConnected = !isConnected},
                        modifier = Modifier
                            .size(24.dp)
                    ) {
                        Icon(
                            imageVector = if (isConnected) Icons.Default.Wifi
                                else Icons.Default.WifiOff,
                            contentDescription = "Network Status",
                            tint = if (isConnected) DarkThemeTextColor
                                else LayoutBackground,
                            modifier = Modifier
                                .size(16.dp)
                        )
                    }*/

                    //Кнопка настроек
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier
                            .size(36.dp)
                    ) {
                        //Иконка настроек
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = AppTheme.colors.textColor,
                            modifier = Modifier
                                .size(24.dp)
                        )
                    }

                    //Кнопка профиля
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFFFFF))
                            .clickable (
                                onClick = onProfileClick
                            )
                    )
                }
            },
            mainContent = {
                //Область панелей с фиксированием свайпа пальцем
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                if (dragAmount > 20) {
                                    isServersExpanded = true
                                } else if (dragAmount < -20) {
                                    isServersExpanded = false
                                }
                            }
                        }
                ) {
                    //Ширина свёрнутой панели
                    val collapsedWidth = 72.dp

                    //Ширина зазора
                    val gap = 8.dp

                    //Ширина развёрнутой панели
                    val expandedWidth = maxWidth - collapsedWidth - gap

                    // Анимация ширины левой панели (Серверы)
                    val leftWidth by animateDpAsState(
                        targetValue = if (isServersExpanded) expandedWidth else collapsedWidth,
                        label = "leftPanelAnimation"
                    )

                    // Анимация ширины правой панели (Чаты)
                    val rightWidth by animateDpAsState(
                        targetValue = if (isServersExpanded) collapsedWidth else expandedWidth,
                        label = "rightPanelAnimation"
                    )

                    //Две панели (Чатов и серверов)
                    Row(
                        modifier = Modifier
                            .fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        //Левая панель (Серверы)
                        Box(
                            modifier = Modifier
                                .width(leftWidth)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(16.dp))
                                .background(AppTheme.colors.layoutBackground)
                        ) {
                            //Вертикально прокручиваемый список серверов
                            if (isChannelListEmpty) {
                                EmptyListAction(
                                    actionText = "Создать канал",
                                    onClick = onCreateChannelClick
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        vertical = 12.dp,
                                        horizontal = 8.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    //Временная заглушка для проверки скрола на 15 серверах
                                    items(15) { index ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(
                                                    MaterialTheme.colorScheme.chatBackground
                                                )
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            // Иконка сервера (всегда фиксирована у левого края, центрирована при 72dp)
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (index % 2 == 0) {
                                                            Color(0xFF5865F2)
                                                        } else {
                                                            Color(0xFF57F287)
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "S${index + 1}",
                                                    color = AppTheme.colors.textColor,
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                            }

                                            //Название сервера и статус (видны при расширении)
                                            if (isServersExpanded) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Text(
                                                        text = "Server Community ${index + 1}",
                                                        color = AppTheme.colors.textColor,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${(index + 1) * 14} members • online",
                                                        color = AppTheme.colors.textColor.copy(
                                                            alpha = 0.6f
                                                        ),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        //Правая панель (Чаты)
                        Box(
                            modifier = Modifier
                                .width(rightWidth)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(16.dp))
                                .background(AppTheme.colors.layoutBackground)
                        ) {
                            //Вертикально прокручиваемый список чатов
                            if (isChatListEmpty) {
                                EmptyListAction(
                                    actionText = "Создать чат",
                                    onClick = onCreateChatClick
                                )
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = uiState.onlyFavorites,
                                            onCheckedChange = onOnlyFavoritesChange
                                        )

                                        if (!isServersExpanded) {
                                            Text(
                                                text = "Только избранные",
                                                color = AppTheme.colors.textColor,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    MainChatRefreshControls(
                                        uiState = uiState,
                                        onRefreshClick = onRetryClick,
                                        onReauthorizeClick = onReauthorizeClick
                                    )

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    ) {
                                        val contentState = if (isChatListEmpty) {
                                            MainContentState.EMPTY
                                        } else {
                                            uiState.contentState
                                        }

                                        when (contentState) {
                                            MainContentState.LOADING -> {
                                                CircularProgressIndicator(
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .size(32.dp)
                                                )
                                            }

                                            MainContentState.EMPTY -> {
                                                EmptyListAction(
                                                    actionText = "Создать чат",
                                                    onClick = onCreateChatClick
                                                )
                                            }

                                            MainContentState.EMPTY_SEARCH -> {
                                                Text(
                                                    text = "Подходящие чаты не найдены",
                                                    color = AppTheme.colors.textColor,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .padding(8.dp)
                                                )
                                            }

                                            MainContentState.OFFLINE -> {
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .padding(16.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Text(
                                                        text = "Нет соединения с сервером",
                                                        color = AppTheme.colors.textColor,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        textAlign = TextAlign.Center
                                                    )

                                                    Text(
                                                        text = "Сохранённых данных для показа пока нет. " +
                                                                "Подключитесь к серверу и повторите загрузку.",
                                                        color = AppTheme.colors.textColor,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        textAlign = TextAlign.Center
                                                    )

                                                    MainChatErrorAction(
                                                        uiState = uiState,
                                                        onRetryClick = onRetryClick,
                                                        onReauthorizeClick = onReauthorizeClick
                                                    )
                                                }
                                            }

                                            MainContentState.ERROR -> {
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .padding(8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = uiState.errorMessage
                                                            ?: "Не удалось загрузить чаты",
                                                        color = AppTheme.colors.textColor,
                                                        textAlign = TextAlign.Center
                                                    )

                                                    MainChatErrorAction(
                                                        uiState = uiState,
                                                        onRetryClick = onRetryClick,
                                                        onReauthorizeClick = onReauthorizeClick
                                                    )
                                                }
                                            }

                                            MainContentState.CONTENT -> {
                                                LazyColumn(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = PaddingValues(
                                                        vertical = 12.dp,
                                                        horizontal = 8.dp
                                                    ),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    items(
                                                        items = uiState.visibleChats,
                                                        key = { chat -> chat.id }
                                                    ) { chat ->
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(52.dp)
                                                                .clip(RoundedCornerShape(16.dp))
                                                                .background(
                                                                    MaterialTheme.colorScheme.chatBackground
                                                                )
                                                                .clickable {
                                                                    onChatClick(chat.id)
                                                                }
                                                                .padding(horizontal = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(40.dp)
                                                                    .clip(CircleShape)
                                                                    .background(
                                                                        MaterialTheme.colorScheme.primaryContainer
                                                                    )
                                                            )

                                                            if (!isServersExpanded) {
                                                                Column(
                                                                    modifier = Modifier.weight(1f),
                                                                    verticalArrangement = Arrangement.Center
                                                                ) {
                                                                    Text(
                                                                        text = chat.title,
                                                                        color = AppTheme.colors.textColor,
                                                                        style = MaterialTheme.typography.titleMedium,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )

                                                                    Text(
                                                                        text = chat.lastMessage,
                                                                        color = AppTheme.colors.textColor.copy(
                                                                            alpha = 0.6f
                                                                        ),
                                                                        style = MaterialTheme.typography.bodyMedium,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    MainChatPagingControls(
                                        uiState = uiState,
                                        onLoadMoreClick = onLoadMoreClick
                                    )
                                }
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun MainChatRefreshControls(
    uiState: MainUiState,
    onRefreshClick: () -> Unit,
    onReauthorizeClick: () -> Unit
) {
    val content = uiState.result as? MainResult.Content
    val operation = content?.operation

    val isBusy =
        operation == MainOperationState.Refreshing ||
                operation == MainOperationState.LoadingMore

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (content?.snapshot?.isLocalSearch == true) {
            Text(
                text = "Поиск среди сохранённых чатов",
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }

        if (
            content != null &&
            content.isStale &&
            !content.snapshot.isLocalSearch
        ) {
            Text(
                text = "Сохранённые данные устарели",
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }

        if (content != null) {
            if (uiState.error == null) {
                TextButton(
                    onClick = onRefreshClick,
                    enabled = !isBusy &&
                            uiState.retryWaitSeconds == 0
                ) {
                    Text(
                        text = if (
                            operation == MainOperationState.Refreshing
                        ) {
                            "Обновление..."
                        } else {
                            "Обновить"
                        }
                    )
                }
            } else {
                Text(
                    text = uiState.errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )

                MainChatErrorAction(
                    uiState = uiState,
                    onRetryClick = onRefreshClick,
                    onReauthorizeClick = onReauthorizeClick
                )
            }
        }

        if (uiState.retryWaitSeconds > 0) {
            Text(
                text = "Повтор через ${uiState.retryWaitSeconds} с",
                color = AppTheme.colors.textColor,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MainChatPagingControls(
    uiState: MainUiState,
    onLoadMoreClick: () -> Unit
) {
    val content = uiState.result as? MainResult.Content
        ?: return

    if (
        uiState.error == NetworkError.Unauthorized ||
        uiState.error is NetworkError.Conflict
    ) {
        return
    }

    if (content.snapshot.nextCursor == null) {
        return
    }

    val operation = content.operation

    val isBusy =
        operation == MainOperationState.Refreshing ||
                operation == MainOperationState.LoadingMore

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (operation == MainOperationState.LoadingMore) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp)
            )
        } else {
            TextButton(
                onClick = onLoadMoreClick,
                enabled = !isBusy && uiState.retryWaitSeconds == 0
            ) {
                Text(
                    text = if (
                        operation is MainOperationState.LoadMoreError
                    ) {
                        "Повторить загрузку"
                    } else {
                        "Загрузить ещё"
                    }
                )
            }
        }
    }
}

@Composable
private fun MainChatErrorAction(
    uiState: MainUiState,
    onRetryClick: () -> Unit,
    onReauthorizeClick: () -> Unit
) {
    val error = uiState.error ?: return

    val title = when (error) {
        NetworkError.Unauthorized ->
            "Войти в демоаккаунт"

        is NetworkError.Conflict -> {
            if (error.reloadAllowed) {
                "Загрузить актуальный список"
            } else {
                "Повторить проверку"
            }
        }

        else -> "Повторить"
    }

    TextButton(
        onClick = {
            when (error) {
                NetworkError.Unauthorized ->
                    onReauthorizeClick()

                else ->
                    onRetryClick()
            }
        },
        enabled = uiState.retryWaitSeconds == 0
    ) {
        Text(title)
    }
}

@Preview(
    name = "Главный - светлая",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    widthDp = 360,
    heightDp = 800
)
@Composable
private fun MainScreenPreview() {
    MessengerTheme(dynamicColor = false) {
        MainScreen(
            inviteToken = null,
            uiState = MainUiState(
                result = MainResult.Content(
                    snapshot = ChatSnapshot(
                        items = listOf(
                            ChatSummary(
                                id = 1,
                                title = "Иван",
                                lastMessage = "Ты на лекции?"
                            ),
                            ChatSummary(
                                id = 2,
                                title = "Некит",
                                lastMessage = "Разбуди утром"
                            )
                        ),
                        nextCursor = null,
                        lastRefreshAtMillis = 0L
                    )
                )
            )
        )
    }
}