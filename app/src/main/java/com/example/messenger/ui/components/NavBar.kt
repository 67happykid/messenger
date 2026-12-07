package com.example.messenger.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.messenger.R
import com.example.messenger.ui.theme.AppTheme
import com.example.messenger.ui.theme.chatBackground

enum class MainTab { HOME, SETTINGS, ACCOUNT }

@Composable
fun Navbar(
    selectedTab: MainTab?,
    onTabClick: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        NavbarButton(Icons.Default.Home, "Главный экран", selectedTab == MainTab.HOME,
            onClick = { onTabClick(MainTab.HOME) }, modifier = Modifier.weight(1f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            FriendsMenu()
        }
        NavbarButton(Icons.Default.Settings, "Настройки", selectedTab == MainTab.SETTINGS,
            onClick = { onTabClick(MainTab.SETTINGS) }, modifier = Modifier.weight(1f))
        NavbarButton(Icons.Default.Person, "Аккаунт", selectedTab == MainTab.ACCOUNT,
            onClick = { onTabClick(MainTab.ACCOUNT) }, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun NavbarButton(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(36.dp).semantics { selected = isSelected }
                .clip(CircleShape)
                .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else AppTheme.colors.textColor
            )
        }
    }
}

@Composable
private fun FriendsMenu() {
    var isFriendsOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isFriendsOpen = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.People, contentDescription = "Друзья", tint = AppTheme.colors.textColor)
        }
        //Выпадающее окно
        DropdownMenu(
            expanded = isFriendsOpen,
            onDismissRequest = { isFriendsOpen = false },
            modifier = Modifier
                .width(280.dp)
                .background(AppTheme.colors.layoutBackground)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Друзья",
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
}
