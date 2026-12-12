package com.example.oneconnect.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.oneconnect.model.SmsSandboxLine
import com.example.oneconnect.viewmodel.SmsGatewayState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmsGatewayScreen(
    state: SmsGatewayState,
    onBack: () -> Unit,
    onSelectLine: (SmsSandboxLine) -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onSignInAgain: () -> Unit
) {
    BackHandler(onBack = onBack)
    val canEdit = !state.isSending && !state.sessionExpired
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val lines = SmsSandboxLine.entries

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Messages", style = type.headlineMedium)
        Surface(color = colors.surface, shape = MaterialTheme.shapes.large) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("Sandbox SMS", style = type.labelLarge, color = colors.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    lines.forEachIndexed { index, line ->
                        SegmentedButton(
                            selected = line == state.line,
                            enabled = canEdit,
                            onClick = { onSelectLine(line) },
                            shape = SegmentedButtonDefaults.itemShape(index, lines.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = colors.primaryContainer,
                                activeContentColor = colors.onPrimaryContainer,
                                inactiveContainerColor = colors.surface
                            )
                        ) {
                            Text("Line ${line.name}")
                        }
                    }
                }
                if (!WindowInsets.isImeVisible) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("From", style = type.labelMedium, color = colors.onSurfaceVariant)
                            Text(state.line.number, style = type.bodyMedium)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("To", style = type.labelMedium, color = colors.onSurfaceVariant)
                            Text(state.line.peer.number, style = type.bodyMedium)
                        }
                    }
                }
            }
        }
        if (state.messages.isEmpty() && state.historyError == null && !state.sessionExpired) {
            Text("No messages on this line yet.", style = type.bodyMedium, color = colors.onSurfaceVariant)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.messages.asReversed(), key = { it.id }) { message ->
                val outgoing = message.fromNumber == state.line.number
                ConversationBubble(outgoing) {
                    val direction = if (outgoing) "Sent" else "Received"
                    Text(
                        if (message.isAutomated) "$direction · AI reply" else direction,
                        style = type.labelMedium
                    )
                    Text(message.body, style = type.bodyLarge)
                }
            }
        }

        if (state.sessionExpired) {
            Text("Your session expired.")
            Button(onClick = onSignInAgain) { Text("Sign in again") }
        } else {
            (state.sendError ?: state.historyError)?.let { Text(it, color = colors.error) }
            if (state.isSending) Text("Sending...", style = type.labelMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("SMS message") },
                    enabled = canEdit,
                    maxLines = 3,
                    shape = MaterialTheme.shapes.medium
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = canEdit && state.draft.isNotBlank()
                ) {
                    Icon(AppIcons.Send, contentDescription = "Send SMS")
                }
            }
        }
    }
}
