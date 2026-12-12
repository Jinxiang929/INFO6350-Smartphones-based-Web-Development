package com.example.oneconnect.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.oneconnect.model.ChatMessage
import com.example.oneconnect.model.MessageTranslation
import com.example.oneconnect.model.TranslationLanguage

@Composable
internal fun TranslationSettings(
    language: TranslationLanguage,
    automatic: Boolean,
    enabled: Boolean,
    onLanguageChange: (TranslationLanguage) -> Unit,
    onAutomaticChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f)) {
            Text("My language", style = MaterialTheme.typography.labelMedium)
            TranslationLanguageMenu(language.label, enabled, onLanguageChange)
        }
        Column {
            Text("Auto-translate", style = MaterialTheme.typography.labelMedium)
            Switch(checked = automatic, onCheckedChange = onAutomaticChange, enabled = enabled)
        }
    }
}

@Composable
internal fun TranslationLanguageMenu(
    label: String,
    enabled: Boolean,
    onSelect: (TranslationLanguage) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            Text(label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TranslationLanguage.entries.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.label) },
                    onClick = {
                        expanded = false
                        onSelect(language)
                    }
                )
            }
        }
    }
}

@Composable
internal fun IncomingTranslation(
    message: ChatMessage,
    language: TranslationLanguage,
    enabled: Boolean,
    onTranslate: () -> Unit
) {
    val translated = message.translation?.takeIf { it.language == language }
    if (translated == null) {
        TextButton(onClick = onTranslate, enabled = enabled) { Text("Translate") }
    } else if (translated.text == message.text.trim()) {
        Text("Translation unchanged", style = MaterialTheme.typography.labelSmall)
    } else {
        Text("Translation (${language.label})", style = MaterialTheme.typography.labelMedium)
        Text(translated.text)
    }
}

@Composable
internal fun TranslationPreviewDialog(
    preview: MessageTranslation,
    original: String,
    isSending: Boolean,
    error: String?,
    onTextChange: (String) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val canSend = !isSending && preview.text.trim().length in 1..2_000
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Preview in ${preview.language.label}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Original", style = MaterialTheme.typography.labelMedium)
                Text(original)
                OutlinedTextField(
                    value = preview.text,
                    onValueChange = onTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Translation") },
                    enabled = !isSending,
                    maxLines = 5
                )
                if (preview.text.trim().length > 2_000) {
                    Text("Shorten the translation to 2,000 characters before sending.")
                }
                SmsDraftButton(text = preview.text, enabled = !isSending)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = canSend) {
                Text(if (isSending) "Sending..." else "Send translation")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isSending) { Text("Cancel") }
        }
    )
}