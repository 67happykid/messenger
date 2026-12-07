package com.example.messenger.ui.settings

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.messenger.data.user.DemoUserRepo
import com.example.messenger.ui.state.AccountEditorStatus
import com.example.messenger.ui.state.AccountEditorUiState
import com.example.messenger.ui.state.AccountField
import com.example.messenger.ui.state.AccountProfileUiState
import com.example.messenger.ui.state.AccountUIState
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AccountViewModel(
    private val userRepo: DemoUserRepo
) : ViewModel() {

    private val _uiState = MutableStateFlow<AccountUIState>(
        AccountUIState.Loading
    )

    val uiState = _uiState.asStateFlow()

    private var profileJob: Job? = null
    private var saveJob: Job? = null

    init {
        loadProfile()
    }

    fun loadProfile() {
        if (saveJob?.isActive == true) return

        profileJob?.cancel()
        _uiState.value = AccountUIState.Loading

        profileJob = viewModelScope.launch {
            try {
                userRepo.profile.collect { profile ->
                    _uiState.update { currentState ->
                        val currentContent =
                            currentState as? AccountUIState.Content

                        AccountUIState.Content(
                            profile = AccountProfileUiState(
                                username = profile.username,
                                email = profile.email,
                                phone = profile.phone
                            ),
                            editor = currentContent?.editor
                                ?: AccountEditorUiState.Closed
                        )
                    }
                }
            } catch (exception: IOException) {
                _uiState.value = AccountUIState.Error(
                    message = "Не удалось загрузить профиль"
                )
            }
        }
    }

    fun openUsernameEditor() {
        openEditor(AccountField.USERNAME)
    }

    fun changeUsernameDraft(value: String) {
        changeDraft(AccountField.USERNAME, value)
    }

    fun dismissUsernameEditor() {
        dismissEditor(AccountField.USERNAME)
    }

    fun saveUsername() {
        saveField(AccountField.USERNAME)
    }

    fun openEmailEditor() {
        openEditor(AccountField.EMAIL)
    }

    fun changeEmailDraft(value: String) {
        changeDraft(AccountField.EMAIL, value)
    }

    fun dismissEmailEditor() {
        dismissEditor(AccountField.EMAIL)
    }

    fun saveEmail() {
        saveField(AccountField.EMAIL)
    }

    fun openPhoneEditor() {
        openEditor(AccountField.PHONE)
    }

    fun changePhoneDraft(value: String) {
        changeDraft(AccountField.PHONE, value)
    }

    fun dismissPhoneEditor() {
        dismissEditor(AccountField.PHONE)
    }

    fun savePhone() {
        saveField(AccountField.PHONE)
    }

    private fun openEditor(field: AccountField) {
        updateContent { content ->
            if (content.editor != AccountEditorUiState.Closed) {
                return@updateContent content
            }

            val draft = when (field) {
                AccountField.USERNAME ->
                    content.profile.username

                AccountField.EMAIL ->
                    content.profile.email.orEmpty()

                AccountField.PHONE ->
                    content.profile.phone.orEmpty()
            }

            content.copy(
                editor = AccountEditorUiState.Editing(
                    field = field,
                    draft = draft
                )
            )
        }
    }

    private fun changeDraft(
        field: AccountField,
        value: String
    ) {
        updateEditor(field) { editor ->
            editor.copy(
                draft = value,
                status = AccountEditorStatus.Input
            )
        }
    }

    private fun dismissEditor(field: AccountField) {
        updateEditor(field) {
            AccountEditorUiState.Closed
        }
    }

    private fun saveField(field: AccountField) {
        val content =
            _uiState.value as? AccountUIState.Content ?: return

        val editor =
            content.editor as? AccountEditorUiState.Editing
                ?: return

        if (editor.field != field) return
        if (editor.status == AccountEditorStatus.Saving) return
        if (saveJob?.isActive == true) return

        val value = normalizeValue(field, editor.draft)
        val error = validateValue(field, value)

        if (error != null) {
            updateEditor(field) {
                it.copy(
                    status = AccountEditorStatus.Invalid(
                        message = error
                    )
                )
            }
            return
        }

        updateEditor(field) {
            it.copy(
                status = AccountEditorStatus.Saving
            )
        }

        saveJob = viewModelScope.launch {
            try {
                when (field) {
                    AccountField.USERNAME ->
                        userRepo.updateUsername(value)

                    AccountField.EMAIL ->
                        userRepo.updateEmail(value)

                    AccountField.PHONE ->
                        userRepo.updatePhone(value)
                }

                updateContent { current ->
                    val currentEditor =
                        current.editor as? AccountEditorUiState.Editing
                            ?: return@updateContent current

                    if (
                        currentEditor.field != field ||
                        currentEditor.status != AccountEditorStatus.Saving
                    ) {
                        return@updateContent current
                    }

                    val updatedProfile = when (field) {
                        AccountField.USERNAME ->
                            current.profile.copy(username = value)

                        AccountField.EMAIL ->
                            current.profile.copy(email = value)

                        AccountField.PHONE ->
                            current.profile.copy(phone = value)
                    }

                    current.copy(
                        profile = updatedProfile,
                        editor = AccountEditorUiState.Closed
                    )
                }
            } catch (exception: IOException) {
                updateContent { current ->
                    val currentEditor =
                        current.editor as? AccountEditorUiState.Editing
                            ?: return@updateContent current

                    if (
                        currentEditor.field != field ||
                        currentEditor.status != AccountEditorStatus.Saving
                    ) {
                        return@updateContent current
                    }

                    current.copy(
                        editor = currentEditor.copy(
                            status = AccountEditorStatus.SaveError(
                                message = saveErrorMessage(field)
                            )
                        )
                    )
                }
            }
        }
    }

    private fun normalizeValue(
        field: AccountField,
        value: String
    ): String {
        return when (field) {
            AccountField.USERNAME -> value

            AccountField.EMAIL -> value.trim()

            AccountField.PHONE -> value.filterNot { character ->
                character.isWhitespace() ||
                        character == '-' ||
                        character == '(' ||
                        character == ')'
            }
        }
    }

    private fun validateValue(
        field: AccountField,
        value: String
    ): String? {
        return when (field) {
            AccountField.USERNAME -> {
                if (value.length in 3..32) {
                    null
                } else {
                    "Введите от 3 до 32 символов"
                }
            }

            AccountField.EMAIL -> {
                if (Patterns.EMAIL_ADDRESS.matcher(value).matches()) {
                    null
                } else {
                    "Введите корректный адрес электронной почты"
                }
            }

            AccountField.PHONE -> {
                val pattern = Regex("""\+[1-9][0-9]{6,14}""")

                if (pattern.matches(value)) {
                    null
                } else {
                    "Введите номер с + и кодом страны: " +
                            "от 7 до 15 цифр"
                }
            }
        }
    }

    private fun saveErrorMessage(field: AccountField): String {
        return when (field) {
            AccountField.USERNAME ->
                "Не удалось сохранить имя. Попробуйте ещё раз"

            AccountField.EMAIL ->
                "Не удалось сохранить почту. Попробуйте ещё раз"

            AccountField.PHONE ->
                "Не удалось сохранить телефон. Попробуйте ещё раз"
        }
    }

    private fun updateContent(
        transform: (AccountUIState.Content) -> AccountUIState.Content
    ) {
        _uiState.update { state ->
            if (state is AccountUIState.Content) {
                transform(state)
            } else {
                state
            }
        }
    }

    private fun updateEditor(
        field: AccountField,
        transform: (AccountEditorUiState.Editing) -> AccountEditorUiState
    ) {
        updateContent { content ->
            val editor =
                content.editor as? AccountEditorUiState.Editing
                    ?: return@updateContent content

            if (
                editor.field != field ||
                editor.status == AccountEditorStatus.Saving
            ) {
                return@updateContent content
            }

            content.copy(
                editor = transform(editor)
            )
        }
    }

    companion object {
        fun factory(
            userRepository: DemoUserRepo
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                AccountViewModel(userRepository)
            }
        }
    }
}