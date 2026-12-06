package com.example.messenger.ui.state

data class UsernameUiState(
    val value: String = "",
    val draft: String = "",
    val error: String? = null,
    val isEditorOpen: Boolean = false,
    val isSaving: Boolean = false
)

data class EmailUiState(
    val value: String? = null,
    val draft: String = "",
    val error: String? = null,
    val isEditorOpen: Boolean = false,
    val isSaving: Boolean = false
)

data class PhoneUiState(
    val value: String? = null,
    val draft: String = "",
    val error: String? = null,
    val isEditorOpen: Boolean = false,
    val isSaving: Boolean = false
)

data class AccountUIState(
    val username: UsernameUiState = UsernameUiState(),
    val email: EmailUiState = EmailUiState(),
    val phone: PhoneUiState = PhoneUiState(),
    val isLoading: Boolean = false,
    val loadError: String? = null
)