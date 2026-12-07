package com.example.messenger.ui.state

sealed interface AccountUIState {

    data object Loading : AccountUIState

    data class Error(
        val message: String
    ) : AccountUIState

    data class Content(
        val profile: AccountProfileUiState,
        val editor: AccountEditorUiState =
            AccountEditorUiState.Closed
    ) : AccountUIState
}

data class AccountProfileUiState(
    val username: String,
    val email: String?,
    val phone: String?
)

enum class AccountField {
    USERNAME,
    EMAIL,
    PHONE
}

sealed interface AccountEditorUiState {

    data object Closed : AccountEditorUiState

    data class Editing(
        val field: AccountField,
        val draft: String,
        val status: AccountEditorStatus =
            AccountEditorStatus.Input
    ) : AccountEditorUiState
}

sealed interface AccountEditorStatus {

    data object Input : AccountEditorStatus

    data class Invalid(
        val message: String
    ) : AccountEditorStatus

    data object Saving : AccountEditorStatus

    data class SaveError(
        val message: String
    ) : AccountEditorStatus
}