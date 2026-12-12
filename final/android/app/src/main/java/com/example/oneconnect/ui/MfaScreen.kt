package com.example.oneconnect.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.oneconnect.viewmodel.LoginUiState
import kotlinx.coroutines.delay

@Composable
fun MfaScreen(
    state: LoginUiState.AwaitingCode,
    isConnected: Boolean,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onBackToSignIn: () -> Unit
) {
    var code by remember(state.challengeId, state.codeVersion) { mutableStateOf("") }
    val canEnterCode = !state.busy && !state.needsNewCode
    var secondsLeft by remember(state.resendAvailableAt) {
        mutableLongStateOf(secondsUntil(state.resendAvailableAt))
    }
    LaunchedEffect(state.resendAvailableAt, state.resendAllowed) {
        while (state.resendAllowed && secondsLeft > 0) {
            delay(250)
            secondsLeft = secondsUntil(state.resendAvailableAt)
        }
    }

    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Verify your email", style = MaterialTheme.typography.headlineSmall)
            Text("Enter the six-digit code for ${state.email}.")

            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { digit -> digit in '0'..'9' }.take(6) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Verification code") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = canEnterCode
            )

            state.notice?.let { Text(it) }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Button(
                onClick = { onVerify(code) },
                enabled = canEnterCode && code.length == 6,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isVerifying) "Verifying..." else "Verify")
            }

            TextButton(
                onClick = onResend,
                enabled = !state.busy && state.resendAllowed && secondsLeft == 0L
            ) {
                Text(
                    when {
                        state.isResending -> "Sending code..."
                        state.resendAllowed && secondsLeft > 0 -> "Resend code in ${secondsLeft}s"
                        else -> "Resend code"
                    }
                )
            }

            TextButton(onClick = onBackToSignIn, enabled = !state.busy) {
                Text("Back to sign in")
            }
        }

        ConnectionIndicator(
            isConnected = isConnected,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
        )
    }
}

private fun secondsUntil(deadline: Long): Long =
    ((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1_000
