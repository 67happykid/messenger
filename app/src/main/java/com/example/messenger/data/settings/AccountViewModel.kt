package com.example.messenger.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.messenger.data.user.DemoUserRepo
import com.example.messenger.ui.state.AccountUIState
import com.example.messenger.ui.state.EmailUiState
import com.example.messenger.ui.state.PhoneUiState
import com.example.messenger.ui.state.UsernameUiState
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.util.Patterns
import kotlinx.coroutines.Job

class AccountViewModel(
    private val userRepo: DemoUserRepo
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AccountUIState(
            isLoading = true
        )
    )

    val uiState = _uiState.asStateFlow()

    private var profileJob: Job? = null

    init {
        loadProfile()
    }

    fun loadProfile() {
        profileJob?.cancel()

        _uiState.update {
            it.copy(
                isLoading = true,
                loadError = null
            )
        }

        profileJob = viewModelScope.launch {
            try {
                userRepo.profile.collect { profile ->
                    _uiState.update { currentState ->
                        currentState.copy(
                            username = currentState.username.copy(
                                value = profile.username
                            ),
                            email = currentState.email.copy(
                                value = profile.email
                            ),
                            phone = currentState.phone.copy(
                                value = profile.phone
                            ),
                            isLoading = false,
                            loadError = null
                        )
                    }
                }
            } catch (exception: IOException) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = "Не удалось загрузить профиль"
                    )
                }
            }
        }
    }

    private fun updateUsername(
        transform: (UsernameUiState) -> UsernameUiState
    ) {
        _uiState.update { state ->
            state.copy(
                username = transform(state.username)
            )
        }
    }

    private fun updateEmail(
        transform: (EmailUiState) -> EmailUiState
    ) {
        _uiState.update { state ->
            state.copy(
                email = transform(state.email)
            )
        }
    }

    private fun updatePhone(
        transform: (PhoneUiState) -> PhoneUiState
    ) {
        _uiState.update { state ->
            state.copy(
                phone = transform(state.phone)
            )
        }
    }

    fun openUsernameEditor() {
        updateUsername {
            it.copy(
                isEditorOpen = true,
                draft = it.value,
                error = null
            )
        }
    }

    fun changeUsernameDraft(value: String) {
        updateUsername {
            if (it.isSaving) it
            else it.copy(draft = value, error = null)
        }
    }

    fun dismissUsernameEditor() {
        updateUsername {
            if (it.isSaving) it
            else it.copy(isEditorOpen = false, error = null)
        }
    }

    fun saveUsername() {
        val field = _uiState.value.username

        if (field.isSaving) return

        val username = field.draft

        if (username.length !in 3..32) {
            updateUsername {
                it.copy(error = "Введите от 3 до 32 символов")
            }
            return
        }

        updateUsername {
            it.copy(isSaving = true, error = null)
        }

        viewModelScope.launch {
            try {
                userRepo.updateUsername(username)

                updateUsername {
                    it.copy(
                        value = username,
                        isEditorOpen = false,
                        isSaving = false
                    )
                }
            } catch (exception: IOException) {
                updateUsername {
                    it.copy(
                        isSaving = false,
                        error = "Не удалось сохранить имя. Попробуйте ещё раз"
                    )
                }
            }
        }
    }

    fun openEmailEditor() {
        updateEmail {
            it.copy(
                isEditorOpen = true,
                draft = it.value.orEmpty(),
                error = null
            )
        }
    }

    fun changeEmailDraft(value: String) {
        updateEmail {
            if (it.isSaving) it
            else it.copy(draft = value, error = null)
        }
    }

    fun dismissEmailEditor() {
        updateEmail {
            if (it.isSaving) it
            else it.copy(isEditorOpen = false, error = null)
        }
    }

    fun saveEmail() {
        val field = _uiState.value.email

        if (field.isSaving) return

        val email = field.draft.trim()

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            updateEmail {
                it.copy(
                    error = "Введите корректный адрес электронной почты"
                )
            }
            return
        }

        updateEmail {
            it.copy(isSaving = true, error = null)
        }

        viewModelScope.launch {
            try {
                userRepo.updateEmail(email)

                updateEmail {
                    it.copy(
                        value = email,
                        isEditorOpen = false,
                        isSaving = false
                    )
                }
            } catch (exception: IOException) {
                updateEmail {
                    it.copy(
                        isSaving = false,
                        error = "Не удалось сохранить почту. Попробуйте ещё раз"
                    )
                }
            }
        }
    }

    fun openPhoneEditor() {
        updatePhone {
            it.copy(
                isEditorOpen = true,
                draft = it.value.orEmpty(),
                error = null
            )
        }
    }

    fun changePhoneDraft(value: String) {
        updatePhone {
            if (it.isSaving) it
            else it.copy(draft = value, error = null)
        }
    }

    fun dismissPhoneEditor() {
        updatePhone {
            if (it.isSaving) it
            else it.copy(isEditorOpen = false, error = null)
        }
    }

    fun savePhone() {
        val field = _uiState.value.phone

        if (field.isSaving) return

        val phone = field.draft.filterNot { character ->
            character.isWhitespace() ||
                    character == '-' ||
                    character == '(' ||
                    character == ')'
        }

        val phonePattern = Regex("""\+[1-9][0-9]{6,14}""")

        if (!phonePattern.matches(phone)) {
            updatePhone {
                it.copy(
                    error = "Введите номер с + и кодом страны: " +
                            "от 7 до 15 цифр"
                )
            }
            return
        }

        updatePhone {
            it.copy(isSaving = true, error = null)
        }

        viewModelScope.launch {
            try {
                userRepo.updatePhone(phone)

                updatePhone {
                    it.copy(
                        value = phone,
                        isEditorOpen = false,
                        isSaving = false
                    )
                }
            } catch (exception: IOException) {
                updatePhone {
                    it.copy(
                        isSaving = false,
                        error = "Не удалось сохранить телефон. " +
                                "Попробуйте ещё раз"
                    )
                }
            }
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