package com.example.mfaemail.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mfaemail.model.AuthResult
import com.example.mfaemail.model.OtpChallenge
import com.example.mfaemail.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data class Login(
        val email: String = "",
        val password: String = "",
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
    ) : AuthUiState

    data class VerifyEmail(
        val email: String,
        val challenge: OtpChallenge,
        val code: String = "",
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
    ) : AuthUiState

    data class EmailVerified(val email: String) : AuthUiState
}

class AuthViewModel(
    private val repository: AuthRepository = AuthRepository(),
) : ViewModel() {
    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Login())
    val uiState = _uiState.asStateFlow()

    fun onEmailChanged(email: String) {
        val state = _uiState.value as? AuthUiState.Login ?: return
        if (state.isLoading) return
        _uiState.value = state.copy(email = email, errorMessage = null)
    }

    fun onPasswordChanged(password: String) {
        val state = _uiState.value as? AuthUiState.Login ?: return
        if (state.isLoading) return
        _uiState.value = state.copy(password = password, errorMessage = null)
    }

    fun onCodeChanged(code: String) {
        val state = _uiState.value as? AuthUiState.VerifyEmail ?: return
        if (state.isLoading) return
        val digits = code.filter { it in '0'..'9' }.take(6)
        _uiState.value = state.copy(code = digits, errorMessage = null)
    }

    fun login() {
        val state = _uiState.value as? AuthUiState.Login ?: return
        if (state.isLoading) return

        val email = state.email.trim()
        if (email.isEmpty() || state.password.isEmpty()) {
            _uiState.value = state.copy(errorMessage = "Enter your email address and password.")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            _uiState.value = when (val result = repository.login(email, state.password)) {
                is AuthResult.Success -> AuthUiState.VerifyEmail(
                    email = email,
                    challenge = result.value,
                )
                is AuthResult.Failure -> state.copy(
                    isLoading = false,
                    errorMessage = result.message,
                )
            }
        }
    }

    fun verifyOtp() {
        val state = _uiState.value as? AuthUiState.VerifyEmail ?: return
        if (state.isLoading) return

        if (state.code.length != 6) {
            _uiState.value = state.copy(errorMessage = "Enter the 6-digit verification code.")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            _uiState.value = when (
                val result = repository.verifyOtp(state.challenge.challengeId, state.code)
            ) {
                is AuthResult.Success -> AuthUiState.EmailVerified(state.email)
                is AuthResult.Failure -> state.copy(
                    isLoading = false,
                    errorMessage = result.message,
                )
            }
        }
    }

    fun backToLogin() {
        val email = when (val state = _uiState.value) {
            is AuthUiState.Login -> return
            is AuthUiState.VerifyEmail -> {
                if (state.isLoading) return
                state.email
            }
            is AuthUiState.EmailVerified -> state.email
        }
        _uiState.value = AuthUiState.Login(email = email)
    }
}