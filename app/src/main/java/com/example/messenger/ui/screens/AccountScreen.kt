package com.example.messenger.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.messenger.ui.state.AccountEditorStatus
import com.example.messenger.ui.state.AccountEditorUiState
import com.example.messenger.ui.state.AccountField
import com.example.messenger.ui.state.AccountProfileUiState
import com.example.messenger.ui.state.AccountUIState
import com.example.messenger.ui.theme.MessengerTheme

private object AccountDimensions {
    val screenPadding = 16.dp
    val itemSpacing = 12.dp
    val textSpacing = 4.dp
    val sectionSpacing = 8.dp
    val cornerRadius = 16.dp
    val iconSize = 24.dp
    val touchTarget = 48.dp
    val minimumRowHeight = 72.dp
}

@Composable
fun AccountScreen(
    state: AccountUIState,
    onBackClick: () -> Unit = {},
    onUsernameClick: () -> Unit = {},
    onEmailClick: () -> Unit = {},
    onPhoneClick: () -> Unit = {},
    onPasswordClick: () -> Unit = {},
    onUsernameDraftChange: (String) -> Unit = {},
    onUsernameSave: () -> Unit = {},
    onUsernameDismiss: () -> Unit = {},
    onEmailDraftChange: (String) -> Unit = {},
    onEmailSave: () -> Unit = {},
    onEmailDismiss: () -> Unit = {},
    onPhoneDraftChange: (String) -> Unit = {},
    onPhoneSave: () -> Unit = {},
    onPhoneDismiss: () -> Unit = {},
    onRetryClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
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
                    .padding(AccountDimensions.sectionSpacing),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(
                    AccountDimensions.sectionSpacing
                )
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(
                        AccountDimensions.touchTarget
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад"
                    )
                }

                Text(
                    text = "Аккаунт",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (state) {
                    AccountUIState.Loading -> {
                        LoadingScreen(
                            message = "Загрузка профиля..."
                        )
                    }

                    is AccountUIState.Error -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(AccountDimensions.screenPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(
                                AccountDimensions.itemSpacing
                            )
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyLarge
                            )

                            TextButton(onClick = onRetryClick) {
                                Text("Повторить")
                            }
                        }
                    }

                    is AccountUIState.Content -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(AccountDimensions.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(
                                AccountDimensions.itemSpacing
                            )
                        ) {
                            AccountSectionHeading(
                                text = "Данные учётной записи"
                            )

                            AccountSettingCard(
                                title = "Имя пользователя",
                                value = state.profile.username.ifBlank {
                                    "Не указано"
                                },
                                icon = Icons.Default.Person,
                                onClick = onUsernameClick
                            )

                            AccountSettingCard(
                                title = "Электронная почта",
                                value = state.profile.email
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Не привязана",
                                icon = Icons.Default.Email,
                                onClick = onEmailClick
                            )

                            AccountSettingCard(
                                title = "Телефон",
                                value = state.profile.phone
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Не привязан",
                                icon = Icons.Default.Phone,
                                onClick = onPhoneClick
                            )

                            AccountSectionHeading(
                                text = "Безопасность"
                            )

                            AccountSettingCard(
                                title = "Изменить пароль",
                                value = "Обновить пароль для входа",
                                icon = Icons.Default.Lock,
                                onClick = onPasswordClick
                            )
                        }
                    }
                }
            }
        }
    }

    if (state is AccountUIState.Content) {
        when (val editor = state.editor) {
            AccountEditorUiState.Closed -> Unit

            is AccountEditorUiState.Editing -> {
                when (editor.field) {
                    AccountField.USERNAME -> {
                        AccountEditorDialog(
                            editor = editor,
                            onDraftChange = onUsernameDraftChange,
                            onSave = onUsernameSave,
                            onDismiss = onUsernameDismiss
                        )
                    }

                    AccountField.EMAIL -> {
                        AccountEditorDialog(
                            editor = editor,
                            onDraftChange = onEmailDraftChange,
                            onSave = onEmailSave,
                            onDismiss = onEmailDismiss
                        )
                    }

                    AccountField.PHONE -> {
                        AccountEditorDialog(
                            editor = editor,
                            onDraftChange = onPhoneDraftChange,
                            onSave = onPhoneSave,
                            onDismiss = onPhoneDismiss
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountEditorDialog(
    editor: AccountEditorUiState.Editing,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val isSaving = editor.status == AccountEditorStatus.Saving

    val errorMessage = when (val status = editor.status) {
        is AccountEditorStatus.Invalid -> status.message
        is AccountEditorStatus.SaveError -> status.message
        AccountEditorStatus.Input,
        AccountEditorStatus.Saving -> null
    }

    val title = when (editor.field) {
        AccountField.USERNAME -> "Имя пользователя"
        AccountField.EMAIL -> "Электронная почта"
        AccountField.PHONE -> "Номер телефона"
    }

    val label = when (editor.field) {
        AccountField.USERNAME -> "Новое имя"
        AccountField.EMAIL -> "Новая почта"
        AccountField.PHONE -> "Новый номер"
    }

    val hint = when (editor.field) {
        AccountField.USERNAME -> "От 3 до 32 символов"
        AccountField.EMAIL -> "Например: user@example.com"
        AccountField.PHONE -> "Укажите +, код страны и номер"
    }

    val description = when (editor.field) {
        AccountField.USERNAME ->
            "Демонстрационный профиль. " +
                    "Изменение не отправляется на сервер."

        AccountField.EMAIL ->
            "Демонстрационный профиль. " +
                    "Письмо подтверждения не отправляется."

        AccountField.PHONE ->
            "Демонстрационный профиль. " +
                    "SMS-подтверждение не отправляется."
    }

    val keyboardType = when (editor.field) {
        AccountField.USERNAME -> KeyboardType.Text
        AccountField.EMAIL -> KeyboardType.Email
        AccountField.PHONE -> KeyboardType.Phone
    }

    AlertDialog(
        onDismissRequest = {
            if (!isSaving) {
                onDismiss()
            }
        },
        title = {
            Text(title)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium
                )

                OutlinedTextField(
                    value = editor.draft,
                    onValueChange = onDraftChange,
                    label = {
                        Text(label)
                    },
                    placeholder = {
                        if (editor.field == AccountField.PHONE) {
                            Text("+7 (999) 123-45-67")
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType
                    ),
                    singleLine = true,
                    enabled = !isSaving,
                    isError = errorMessage != null,
                    supportingText = {
                        Text(errorMessage ?: hint)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = !isSaving
            ) {
                Text(
                    text = if (isSaving) {
                        "Сохранение..."
                    } else {
                        "Сохранить"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) {
                Text("Отмена")
            }
        }
    )
}

@Composable
private fun AccountSectionHeading(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(top = AccountDimensions.sectionSpacing)
            .semantics { heading() }
    )
}

@Composable
private fun AccountSettingCard(
    title: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            AccountDimensions.cornerRadius
        ),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier
                .heightIn(
                    min = AccountDimensions.minimumRowHeight
                )
                .padding(AccountDimensions.screenPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                AccountDimensions.itemSpacing
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(
                    AccountDimensions.iconSize
                )
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(
                    AccountDimensions.textSpacing
                )
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector =
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(
                    AccountDimensions.iconSize
                )
            )
        }
    }
}

private fun previewAccountContent(): AccountUIState.Content {
    return AccountUIState.Content(
        profile = AccountProfileUiState(
            username = "user_001",
            email = "user@example.com",
            phone = null
        )
    )
}

@Preview(
    name = "Аккаунт - светлая тема",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    widthDp = 360,
    heightDp = 800
)
@Preview(
    name = "Аккаунт - тёмная тема",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 360,
    heightDp = 800
)
@Composable
private fun AccountScreenPreview() {
    MessengerTheme(dynamicColor = false) {
        AccountScreen(
            state = previewAccountContent()
        )
    }
}

@Preview(
    name = "Аккаунт - загрузка",
    showBackground = true
)
@Composable
private fun AccountLoadingPreview() {
    MessengerTheme(dynamicColor = false) {
        AccountScreen(
            state = AccountUIState.Loading
        )
    }
}

@Preview(
    name = "Аккаунт - ошибка загрузки",
    showBackground = true
)
@Composable
private fun AccountErrorPreview() {
    MessengerTheme(dynamicColor = false) {
        AccountScreen(
            state = AccountUIState.Error(
                message = "Не удалось загрузить профиль"
            )
        )
    }
}

@Preview(
    name = "Аккаунт - ошибка ввода",
    showBackground = true
)
@Composable
private fun AccountInvalidInputPreview() {
    MessengerTheme(dynamicColor = false) {
        AccountScreen(
            state = previewAccountContent().copy(
                editor = AccountEditorUiState.Editing(
                    field = AccountField.USERNAME,
                    draft = "А",
                    status = AccountEditorStatus.Invalid(
                        message = "Введите от 3 до 32 символов"
                    )
                )
            )
        )
    }
}

@Preview(
    name = "Аккаунт - сохранение",
    showBackground = true
)
@Composable
private fun AccountSavingPreview() {
    MessengerTheme(dynamicColor = false) {
        AccountScreen(
            state = previewAccountContent().copy(
                editor = AccountEditorUiState.Editing(
                    field = AccountField.EMAIL,
                    draft = "new@example.com",
                    status = AccountEditorStatus.Saving
                )
            )
        )
    }
}