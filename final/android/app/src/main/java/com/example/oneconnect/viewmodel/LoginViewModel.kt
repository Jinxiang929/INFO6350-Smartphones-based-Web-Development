package com.example.oneconnect.viewmodel

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.repository.AuthRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.oneconnect.model.LoginResponse
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

sealed interface LoginUiState {
    data object Ready : LoginUiState
    data object Submitting : LoginUiState
    data object SigningOut : LoginUiState
    data class AwaitingCode(
        val email: String,
        val challengeId: String,
        val resendToken: String,
        val resendAvailableAt: Long,
        val isVerifying: Boolean = false,
        val isResending: Boolean = false,
        val resendAllowed: Boolean = true,
        val error: String? = null,
        val notice: String? = null,
        val needsNewCode: Boolean = false,
        val codeVersion: Int = 0
    ) : LoginUiState {
        val busy: Boolean get() = isVerifying || isResending
    }
    data class SignedIn(val email: String, val accessToken: String) : LoginUiState
    data class Error(val message: String) : LoginUiState
}

class LoginViewModel(
    private val repository: AuthRepository = AuthRepository()
) : ViewModel() {
    private val _uiState = MutableStateFlow<LoginUiState>(LoginUiState.Ready)
    val uiState = _uiState.asStateFlow()

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            startSignIn("Invalid email or password.") {
                repository.login(email.trim(), password)
            }
        }
    }

    suspend fun signInWithGoogle(requestIdToken: suspend (String, String) -> String) {
        startSignIn("Google sign-in expired or was rejected. Try again.") {
            val options = repository.createGoogleNonce()
            val serverClientId = options.serverClientId
            val nonce = options.nonce
            if (serverClientId.isNullOrBlank() || nonce.isNullOrBlank()) {
                throw JsonParseException("Incomplete Google sign-in options.")
            }

            val idToken = requestIdToken(serverClientId, nonce)
            repository.loginWithGoogle(idToken)
        }
    }

    private suspend fun startSignIn(
        rejectedMessage: String,
        requestChallenge: suspend () -> LoginResponse
    ) {
        val current = _uiState.value
        if (current != LoginUiState.Ready && current !is LoginUiState.Error) return
        _uiState.value = LoginUiState.Submitting

        _uiState.value = try {
            val response = requestChallenge()
            val email = response.email
            val challengeId = response.challengeId
            val resendToken = response.resendToken
            if (response.status == "otp_required" && !email.isNullOrBlank() &&
                !challengeId.isNullOrBlank() && !resendToken.isNullOrBlank()
            ) {
                LoginUiState.AwaitingCode(
                    email = email,
                    challengeId = challengeId,
                    resendToken = resendToken,
                    resendAvailableAt = resendDeadline(response.resendAfterSeconds ?: 30),
                    error = if (response.emailSent == false) {
                        "We could not confirm the email was sent. Request another code below."
                    } else null
                )
            } else {
                LoginUiState.Error("Flask returned an incomplete verification challenge.")
            }
        } catch (error: CancellationException) {
            _uiState.value = LoginUiState.Ready
            throw error
        } catch (_: GetCredentialCancellationException) {
            LoginUiState.Ready
        } catch (_: NoCredentialException) {
            LoginUiState.Error("Add a Google account to this device and try again.")
        } catch (_: GetCredentialException) {
            LoginUiState.Error("Google sign-in failed. Check Play services and OAuth settings.")
        } catch (_: GoogleIdTokenParsingException) {
            LoginUiState.Error("Could not read the Google sign-in response.")
        } catch (error: HttpException) {
            LoginUiState.Error(
                when (error.code()) {
                    401 -> rejectedMessage
                    429 -> "Wait 30 seconds before requesting another code."
                    502 -> "Could not send the verification email. Check Mailgun and try again."
                    else -> "Sign-in failed (HTTP ${error.code()})."
                }
            )
        } catch (_: IOException) {
            LoginUiState.Error("Could not connect to Flask. Try again.")
        } catch (_: JsonParseException) {
            LoginUiState.Error("Flask returned invalid JSON.")
        }
    }

    private fun resendDeadline(seconds: Int): Long =
        SystemClock.elapsedRealtime() + seconds.coerceAtLeast(0) * 1_000L

    fun resendCode() {
        val challenge = _uiState.value as? LoginUiState.AwaitingCode ?: return
        if (challenge.busy || !challenge.resendAllowed ||
            SystemClock.elapsedRealtime() < challenge.resendAvailableAt
        ) return

        val pending = challenge.copy(
            isResending = true,
            error = null,
            notice = null,
            codeVersion = challenge.codeVersion + 1
        )
        _uiState.value = pending
        viewModelScope.launch {
            val next = try {
                val response = repository.resendCode(challenge.resendToken)
                pending.copy(
                    needsNewCode = false,
                    resendAllowed = response.resendsRemaining != 0,
                    resendAvailableAt = resendDeadline(response.resendAfterSeconds ?: 30),
                    notice = "A new code was requested. Use the latest email."
                )
            } catch (error: HttpException) {
                val retryAfter = error.response()?.headers()?.get("Retry-After")?.toIntOrNull()
                when (error.code()) {
                    401, 410 -> pending.copy(
                        needsNewCode = true,
                        resendAllowed = false,
                        error = "This verification session has ended. Sign in again."
                    )
                    429 -> if (retryAfter != null) {
                        pending.copy(
                            resendAvailableAt = resendDeadline(retryAfter),
                            error = "Wait before requesting another code."
                        )
                    } else {
                        pending.copy(
                            resendAllowed = false,
                            error = "No more codes can be requested for this session."
                        )
                    }
                    502 -> pending.copy(
                        resendAvailableAt = resendDeadline(retryAfter ?: 30),
                        error = "Could not send another code. Try again."
                    )
                    else -> pending.copy(error = "Could not resend the code (HTTP ${error.code()}).")
                }
            } catch (_: IOException) {
                pending.copy(error = "Could not connect to Flask. Try again.")
            } catch (_: JsonParseException) {
                pending.copy(error = "Flask returned an invalid resend response.")
            }
            _uiState.value = next.copy(isResending = false)
        }
    }

    fun verifyCode(code: String) {
        val challenge = _uiState.value as? LoginUiState.AwaitingCode ?: return
        if (challenge.busy || challenge.needsNewCode ||
            code.length != 6 || code.any { it !in '0'..'9' }
        ) return

        _uiState.value = challenge.copy(isVerifying = true, error = null, notice = null)
        viewModelScope.launch {
            _uiState.value = try {
                val response = repository.verifyCode(challenge.challengeId, code)
                val email = response.email
                val accessToken = response.accessToken

                if (email.isNullOrBlank() || accessToken.isNullOrBlank()) {
                    challenge.copy(error = "Flask returned an incomplete sign-in response.")
                } else {
                    LoginUiState.SignedIn(email, accessToken)
                }
            } catch (error: HttpException) {
                when (error.code()) {
                    401 -> challenge.copy(error = "Incorrect verification code.")
                    409 -> challenge.copy(
                        error = if (challenge.resendAllowed) {
                            "This code expired. Request a new code."
                        } else {
                            "This code expired. Sign in again."
                        },
                        notice = null,
                        needsNewCode = true
                    )
                    410 -> challenge.copy(
                        error = "This code is no longer valid. Sign in again.",
                        notice = null,
                        needsNewCode = true,
                        resendAllowed = false
                    )
                    else -> challenge.copy(error = "Verification failed (HTTP ${error.code()}).")
                }
            } catch (_: IOException) {
                challenge.copy(error = "Could not connect to Flask. Try again.")
            } catch (_: JsonParseException) {
                challenge.copy(error = "Flask returned invalid JSON.")
            }
        }
    }

    fun signOut(clearCredentialState: suspend () -> Unit) {
        val session = _uiState.value as? LoginUiState.SignedIn ?: return
        _uiState.value = LoginUiState.SigningOut

        viewModelScope.launch {
            val credentialCleanup = launch {
                try {
                    withTimeoutOrNull(2_000) { clearCredentialState() }
                } catch (_: ClearCredentialException) {
                    // The credential provider is optional for OneConnect sign-out.
                }
            }
            val serverConfirmed = withTimeoutOrNull(4_000) {
                try {
                    repository.logout(session.accessToken)
                    true
                } catch (error: HttpException) {
                    error.code() == 401
                } catch (_: IOException) {
                    false
                }
            } == true
            credentialCleanup.join()

            _uiState.value = if (serverConfirmed) {
                LoginUiState.Ready
            } else {
                LoginUiState.Error("Signed out on this device. Server sign-out could not be confirmed.")
            }
        }
    }

    fun backToSignIn() {
        val challenge = _uiState.value as? LoginUiState.AwaitingCode ?: return
        if (!challenge.busy) {
            _uiState.value = LoginUiState.Ready
        }
    }
}
