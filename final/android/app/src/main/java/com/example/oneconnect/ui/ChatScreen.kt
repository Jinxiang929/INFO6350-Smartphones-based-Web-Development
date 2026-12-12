package com.example.oneconnect.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.oneconnect.model.TranslationLanguage
import com.example.oneconnect.viewmodel.ChatUiState
import com.example.oneconnect.viewmodel.VoiceInputState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onBookAppointment: (String) -> Unit,
    onViewAppointments: () -> Unit,
    onMyLanguageChange: (TranslationLanguage) -> Unit,
    onAutoTranslateChange: (Boolean) -> Unit,
    onPreviewTranslation: (TranslationLanguage) -> Unit,
    onPreviewTextChange: (String) -> Unit,
    onCancelPreview: () -> Unit,
    onConfirmPreview: () -> Unit,
    onTranslateIncoming: (Int) -> Unit,
    onToggleRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onMicrophonePermissionDenied: () -> Unit,
    onToggleReplyPlayback: (Int) -> Unit,
    onStopPlayback: () -> Unit,
    onSignInAgain: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleRecording() else onMicrophonePermissionDenied()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        onCancelRecording()
        onStopPlayback()
    }

    val canEdit = state.canCompose
    val isRecording = state.voiceInput == VoiceInputState.Recording
    val isTooLong = state.draft.trim().length > 2_000
    val listState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var showLanguages by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    if (showLanguages) {
        AlertDialog(
            onDismissRequest = { showLanguages = false },
            title = { Text("Language settings") },
            text = {
                TranslationSettings(
                    language = state.myLanguage,
                    automatic = state.autoTranslate,
                    enabled = canEdit,
                    onLanguageChange = onMyLanguageChange,
                    onAutomaticChange = onAutoTranslateChange
                )
            },
            confirmButton = { TextButton(onClick = { showLanguages = false }) { Text("Done") } }
        )
    }

    state.translationPreview?.let { preview ->
        TranslationPreviewDialog(
            preview = preview,
            original = state.draft,
            isSending = state.isSending,
            error = state.error,
            onTextChange = onPreviewTextChange,
            onCancel = onCancelPreview,
            onConfirm = onConfirmPreview
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Ask OneConnect",
                modifier = Modifier.weight(1f),
                style = type.headlineSmall
            )
            TextButton(onClick = { showLanguages = true }, enabled = canEdit) {
                Text("Languages")
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.messages.isEmpty() && !state.sessionExpired) {
                item {
                    Text("Ask about appointments, payments, or messages.", color = colors.onSurfaceVariant)
                }
            }
            itemsIndexed(state.messages) { index, message ->
                val playback = state.playback?.takeIf { it.messageIndex == index }
                ConversationBubble(message.isUser) {
                    if (!message.isUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("OneConnect AI", style = type.labelLarge)
                                Text(
                                    "AI-generated voice",
                                    style = type.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            val playbackAction = when {
                                playback == null -> "Play reply"
                                playback.isPlaying -> "Stop playback"
                                else -> "Cancel audio generation"
                            }
                            FilledTonalIconButton(
                                onClick = { onToggleReplyPlayback(index) },
                                enabled = canEdit,
                                modifier = Modifier.semantics { contentDescription = playbackAction }
                            ) {
                                if (playback != null && !playback.isPlaying) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playback == null) AppIcons.Play else AppIcons.Stop,
                                        contentDescription = null
                                    )
                                }
                            }
                        }
                    }
                    Text(message.text, style = type.bodyLarge)
                    if (!message.isUser) {
                        IncomingTranslation(
                            message = message,
                            language = state.myLanguage,
                            enabled = canEdit,
                            onTranslate = { onTranslateIncoming(index) }
                        )
                        val bookingStoreId = message.bookingStoreId
                        if (message.viewAppointments || bookingStoreId != null) {
                            OutlinedButton(
                                onClick = {
                                    if (message.viewAppointments) onViewAppointments()
                                    else if (bookingStoreId != null) onBookAppointment(bookingStoreId)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.sessionExpired
                            ) {
                                Text(if (message.viewAppointments) "View My Appointments" else "Book an Appointment")
                            }
                        }
                    }
                }
            }
        }

        state.error?.let { Text(it, color = colors.error) }
        if (state.sessionExpired) {
            Button(onClick = onSignInAgain) { Text("Sign in again") }
        } else {
            when {
                isRecording -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recording...", color = colors.error, style = type.labelLarge)
                    TextButton(onClick = onCancelRecording) { Text("Cancel") }
                }
                state.voiceInput == VoiceInputState.Transcribing -> Text("Transcribing...", style = type.labelMedium)
                state.isSending -> Text("Waiting for reply...", style = type.labelMedium)
                state.isTranslating -> Text("Translating...", style = type.labelMedium)
            }
            if (isTooLong) {
                Text("Shorten the message to 2,000 characters before sending.", color = colors.error)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Your message") },
                    enabled = canEdit,
                    maxLines = 3,
                    shape = MaterialTheme.shapes.medium
                )
                FilledTonalIconButton(
                    onClick = {
                        if (isRecording || ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            onToggleRecording()
                        } else {
                            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = canEdit || isRecording,
                    colors = if (isRecording) {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.errorContainer,
                            contentColor = colors.onErrorContainer
                        )
                    } else {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    }
                ) {
                    Icon(
                        imageVector = if (isRecording) AppIcons.Stop else AppIcons.Mic,
                        contentDescription = if (isRecording) "Stop and transcribe" else "Record audio"
                    )
                }
                FilledIconButton(
                    onClick = onSend,
                    enabled = canEdit && !isTooLong && state.draft.isNotBlank()
                ) {
                    Icon(AppIcons.Send, contentDescription = "Send message")
                }
            }
            if (state.draft.isNotBlank()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TranslationLanguageMenu(
                        label = "Translate draft",
                        enabled = canEdit && !isTooLong,
                        onSelect = onPreviewTranslation
                    )
                    SmsDraftButton(text = state.draft, enabled = canEdit)
                }
            }
        }
    }
}
