package com.example.oneconnect.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType

private val smsNumberPattern = Regex("""^\+?[0-9]{3,15}$""")

@Composable
internal fun SmsDraftButton(text: String, enabled: Boolean) {
    val context = LocalContext.current
    val body = text.trim()
    var showRecipient by remember { mutableStateOf(false) }
    var recipient by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    OutlinedButton(
        onClick = {
            error = null
            showRecipient = true
        },
        enabled = enabled && body.isNotEmpty()
    ) {
        Text("Use as SMS")
    }

    if (showRecipient) {
        val number = recipient.filterNot { it.isWhitespace() || it in "-()." }
        val isValidNumber = smsNumberPattern.matches(number)

        AlertDialog(
            onDismissRequest = { showRecipient = false },
            title = { Text("SMS recipient") },
            text = {
                Column {
                    OutlinedTextField(
                        value = recipient,
                        onValueChange = {
                            recipient = it
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Phone number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        isError = recipient.isNotBlank() && !isValidNumber
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = isValidNumber && body.isNotEmpty(),
                    onClick = {
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
                            .putExtra("sms_body", body)

                        try {
                            context.startActivity(intent)
                            showRecipient = false
                        } catch (_: ActivityNotFoundException) {
                            error = "No SMS app is available on this device."
                        }
                    }
                ) {
                    Text("Open Messages")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecipient = false }) { Text("Cancel") }
            }
        )
    }
}