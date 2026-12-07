package com.example.messenger.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.theme.MessengerTheme
import com.example.messenger.ui.theme.chatBackground
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.style.TextAlign
import com.example.messenger.domain.ChatSummary
import com.example.messenger.ui.state.MainContentState
import com.example.messenger.ui.state.MainUiState
import com.example.messenger.data.settings.MainHeaderLayout
import com.example.messenger.ui.components.DraggableMainHeader
import com.example.messenger.ui.components.Navbar
import com.example.messenger.ui.components.MainTab
import androidx.compose.foundation.layout.imePadding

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
    headerLayout: MainHeaderLayout = MainHeaderLayout(),
    onHeaderLayoutChange: ((MainHeaderLayout) -> Unit)? = null,
    onServerClick: () -> Unit = {}
) {
    if (inviteToken != null) {
        //Обрабатываем переход по ссылке-приглашению в друзья
    }

    //Состояние, расширена ли область серверов (по умолчанию false)
    var isServersExpanded by rememberSaveable { mutableStateOf(false) }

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
                Navbar(
                    selectedTab = MainTab.HOME,
                    onTabClick = { tab ->
                        when (tab) {
                            MainTab.HOME -> Unit
                            MainTab.SETTINGS -> onSettingsClick()
                            MainTab.ACCOUNT -> onProfileClick()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            },
            savedLayout = headerLayout,
            onLayoutChange = onHeaderLayoutChange,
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
                                                .clickable(onClick = onServerClick)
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

                                                    TextButton(onClick = onRetryClick) {
                                                        Text("Повторить")
                                                    }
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
                                }
                            }
                        }
                    }
                }
            }
        )
    }
}

@Preview(
    name = "Главный - светлая",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    widthDp = 360,
    heightDp = 800
)
@Preview(
    name = "Главный - тёмная",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 360,
    heightDp = 800
)
@Composable
private fun MainScreenPreview() {
    MessengerTheme(dynamicColor = false) {
        MainScreen(
            inviteToken = null,
            uiState = MainUiState(
                visibleChats = listOf(
                    ChatSummary(
                        id = 1,
                        title = "Иван",
                        lastMessage = "Ты на лекции? Го во ВкусВилл"
                    ),
                    ChatSummary(
                        id = 2,
                        title = "Некит",
                        lastMessage = "Разбуди пж часов в 9-10"
                    )
                ),
                contentState = MainContentState.CONTENT
            )
        )
    }
}