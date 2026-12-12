package com.example.oneconnect.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.model.SmsGatewayMessage
import com.example.oneconnect.model.SmsGatewayRequest
import com.example.oneconnect.model.SmsSandboxLine
import com.example.oneconnect.repository.SmsGatewayRepository
import com.google.gson.JsonParseException
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class SmsGatewayState(
    val isOpen: Boolean = false,
    val line: SmsSandboxLine = SmsSandboxLine.A,
    val draft: String = "",
    val messages: List<SmsGatewayMessage> = emptyList(),
    val isSending: Boolean = false,
    val historyError: String? = null,
    val sendError: String? = null,
    val sessionExpired: Boolean = false
)

class SmsGatewayViewModel : ViewModel() {
    private val repository = SmsGatewayRepository()
    private val _uiState = MutableStateFlow(SmsGatewayState())
    val uiState = _uiState.asStateFlow()
    private var watchJob: Job? = null
    private var sendJob: Job? = null
    private var pendingRequest: SmsGatewayRequest? = null

    fun setOpen(open: Boolean) {
        _uiState.update { it.copy(isOpen = open) }
    }

    fun selectLine(line: SmsSandboxLine) {
        _uiState.update { if (it.isSending) it else it.copy(line = line, sendError = null) }
    }

    fun updateDraft(text: String) {
        _uiState.update { if (it.isSending) it else it.copy(draft = text.take(480)) }
    }

    fun startWatching(accessToken: String) {
        stopWatching()
        watchJob = viewModelScope.launch {
            while (!_uiState.value.sessionExpired) {
                try {
                    mergeMessages(repository.listMessages(accessToken))
                    _uiState.update { it.copy(historyError = null) }
                } catch (error: HttpException) {
                    if (error.code() == 401) {
                        expireSession()
                        break
                    }
                    _uiState.update { it.copy(historyError = "Could not refresh SMS messages.") }
                } catch (_: IOException) {
                    _uiState.update { it.copy(historyError = "Could not reach Flask. Retrying...") }
                } catch (_: JsonParseException) {
                    _uiState.update { it.copy(historyError = "Invalid SMS history response.") }
                }
                delay(3_000)
            }
        }
    }

    fun stopWatching() {
        watchJob?.cancel()
        watchJob = null
    }

    fun send(accessToken: String) {
        val state = _uiState.value
        val body = state.draft.trim()
        if (body.isEmpty() || state.isSending || state.sessionExpired) return

        val request = pendingRequest?.takeIf {
            it.fromNumber == state.line.number && it.body == body
        } ?: SmsGatewayRequest(
            requestId = UUID.randomUUID().toString(),
            fromNumber = state.line.number,
            toNumber = state.line.peer.number,
            body = body
        )
        pendingRequest = request

        _uiState.update { it.copy(isSending = true, sendError = null) }
        sendJob = viewModelScope.launch {
            try {
                mergeMessages(listOf(repository.sendMessage(accessToken, request)))
                pendingRequest = null
                _uiState.update { it.copy(draft = "") }
            } catch (error: HttpException) {
                if (error.code() == 401) expireSession()
                else _uiState.update { it.copy(sendError = "Send failed (HTTP ${error.code()}).") }
            } catch (_: IOException) {
                _uiState.update { it.copy(sendError = "Could not confirm delivery. Tap Send to retry.") }
            } catch (_: JsonParseException) {
                _uiState.update { it.copy(sendError = "Invalid SMS response. Tap Send to retry.") }
            } finally {
                _uiState.update { it.copy(isSending = false) }
            }
        }
    }

    fun reset() {
        stopWatching()
        sendJob?.cancel()
        pendingRequest = null
        _uiState.value = SmsGatewayState()
    }

    private fun mergeMessages(messages: List<SmsGatewayMessage>) {
        _uiState.update { state ->
            state.copy(
                messages = (state.messages + messages)
                    .distinctBy { it.id }
                    .sortedBy { it.id }
                    .takeLast(100)
            )
        }
    }

    private fun expireSession() {
        _uiState.update { it.copy(sessionExpired = true) }
    }
}