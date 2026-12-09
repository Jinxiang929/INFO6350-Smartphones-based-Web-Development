package com.example.mfaemail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mfaemail.viewmodel.AuthUiState
import com.example.mfaemail.viewmodel.AuthViewModel

@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    BackHandler(enabled = uiState is AuthUiState.VerifyEmail) {
        viewModel.backToLogin()
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            OutlinedCard(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (val state = uiState) {
                        is AuthUiState.Login -> LoginForm(
                            state = state,
                            onEmailChanged = viewModel::onEmailChanged,
                            onPasswordChanged = viewModel::onPasswordChanged,
                            onSubmit = {
                                focusManager.clearFocus()
                                viewModel.login()
                            },
                        )

                        is AuthUiState.VerifyEmail -> VerifyEmailForm(
                            state = state,
                            onCodeChanged = viewModel::onCodeChanged,
                            onSubmit = {
                                focusManager.clearFocus()
                                viewModel.verifyOtp()
                            },
                            onBack = viewModel::backToLogin,
                        )

                        is AuthUiState.EmailVerified -> {
                            AuthHeading("Email verified", state.email)
                            Button(
                                onClick = viewModel::backToLogin,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Back to sign-in")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginForm(
    state: AuthUiState.Login,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    AuthHeading("Sign in to MFAEmail", "Use the email address and password you registered for MFAEmail.")

    OutlinedTextField(
        value = state.email,
        onValueChange = onEmailChanged,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Email address") },
        singleLine = true,
        enabled = !state.isLoading,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
        ),
    )

    OutlinedTextField(
        value = state.password,
        onValueChange = onPasswordChanged,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Password") },
        singleLine = true,
        enabled = !state.isLoading,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
    )

    AuthError(state.errorMessage)
    Button(
        onClick = onSubmit,
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.isLoading,
    ) {
        Text(if (state.isLoading) "Sending..." else "Send verification code")
    }
}

@Composable
private fun VerifyEmailForm(
    state: AuthUiState.VerifyEmail,
    onCodeChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    AuthHeading("Enter verification code", "A verification code was sent to ${state.email}.")

    OutlinedTextField(
        value = state.code,
        onValueChange = onCodeChanged,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("6-digit code") },
        singleLine = true,
        enabled = !state.isLoading,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        isError = state.errorMessage != null,
    )

    AuthError(state.errorMessage)
    Button(
        onClick = onSubmit,
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.isLoading,
    ) {
        Text(if (state.isLoading) "Verifying..." else "Verify email")
    }
    TextButton(
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.isLoading,
    ) {
        Text("Back to sign-in")
    }
}

@Composable
private fun AuthHeading(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AuthError(message: String?) {
    if (message == null) return
    Text(
        text = message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}