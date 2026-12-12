package com.example.oneconnect.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.oneconnect.audio.AudioRecorder
import com.example.oneconnect.repository.SpeechRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.model.ChatMessage
import com.example.oneconnect.repository.ChatRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import com.example.oneconnect.audio.SpeechPlayer
import java.io.File
import com.example.oneconnect.model.MessageTranslation
import com.example.oneconnect.model.TranslationLanguage

enum class VoiceInputState {
    Idle, Recording, Transcribing
}
data class ReplyPlayback(val messageIndex: Int, val isPlaying: Boolean = false)
data class ChatUiState(
    val isOpen: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val draft: String = "",
    val isSending: Boolean = false,
    val myLanguage: TranslationLanguage = TranslationLanguage.SIMPLIFIED_CHINESE,
    val autoTranslate: Boolean = false,
    val translationPreview: MessageTranslation? = null,
    val isTranslating: Boolean = false,
    val voiceInput: VoiceInputState = VoiceInputState.Idle,
    val playback: ReplyPlayback? = null,
    val error: String? = null,
    val sessionExpired: Boolean = false
) {
    val canCompose: Boolean
        get() = !isSending && !isTranslating && !sessionExpired &&
                translationPreview == null && voiceInput == VoiceInputState.Idle
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ChatRepository()
    private val speechRepository = SpeechRepository()
    private val recorder = AudioRecorder(application)
    private val speechPlayer = SpeechPlayer(application)
    private var sendJob: Job? = null
    private var playbackJob: Job? = null
    private var playbackFile: File? = null
    private var recordingTimer: Job? = null
    private var transcriptionJob: Job? = null
    private var translationJob: Job? = null
    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState = _uiState.asStateFlow()

    fun setChatOpen(isOpen: Boolean) {
        if (!isOpen) {
            cancelRecording()
            stopPlayback()
        }
        _uiState.update { it.copy(isOpen = isOpen) }
    }

    fun updateDraft(value: String) {
        _uiState.update { if (it.canCompose) it.copy(draft = value) else it }
    }

    fun setMyLanguage(language: TranslationLanguage) {
        _uiState.update { if (it.canCompose) it.copy(myLanguage = language) else it }
    }

    fun setAutoTranslate(enabled: Boolean) {
        _uiState.update { if (it.canCompose) it.copy(autoTranslate = enabled) else it }
    }

    fun previewTranslation(language: TranslationLanguage, accessToken: String) {
        val current = _uiState.value
        val source = current.draft.trim()
        if (!current.canCompose || source.length !in 1..2_000) return

        translate(source, language, accessToken) { state, translated ->
            state.copy(translationPreview = translated)
        }
    }

    fun updatePreviewText(text: String) {
        _uiState.update { state ->
            val preview = state.translationPreview
            if (preview == null || state.isSending) state
            else state.copy(translationPreview = preview.copy(text = text))
        }
    }

    fun cancelPreview() {
        _uiState.update { state ->
            if (state.isSending) state else state.copy(translationPreview = null, error = null)
        }
    }

    fun translateIncoming(index: Int, accessToken: String) {
        val current = _uiState.value
        val message = current.messages.getOrNull(index) ?: return
        val language = current.myLanguage
        if (!current.canCompose || message.isUser || message.translation?.language == language) return

        translate(message.text, language, accessToken) { state, translated ->
            state.copy(
                messages = state.messages.mapIndexed { position, original ->
                    if (position == index) original.copy(translation = translated) else original
                }
            )
        }
    }

    private fun translate(
        text: String,
        language: TranslationLanguage,
        accessToken: String,
        applyResult: (ChatUiState, MessageTranslation) -> ChatUiState
    ) {
        stopPlayback()
        _uiState.update { it.copy(isTranslating = true, error = null) }
        translationJob = viewModelScope.launch {
            try {
                val translated = MessageTranslation(
                    language,
                    repository.translate(accessToken, text, language)
                )
                _uiState.update { applyResult(it, translated).copy(isTranslating = false) }
            } catch (error: HttpException) {
                val message = when (error.code()) {
                    401 -> "Your session expired. Sign in again to continue."
                    429 -> "The OpenAI API quota or rate limit was reached."
                    504 -> "Translation took too long. Try again."
                    else -> "Translation failed (HTTP ${error.code()})."
                }
                showError(message, sessionExpired = error.code() == 401)
            } catch (_: IOException) {
                showError("Could not reach Flask. Check the connection and try again.")
            } catch (_: JsonParseException) {
                showError("Flask returned an invalid translation.")
            }
        }
    }

    fun sendMessage(accessToken: String) {
        val current = _uiState.value
        if (current.canCompose) sendText(current.draft, accessToken)
    }

    fun confirmTranslation(accessToken: String) {
        val text = _uiState.value.translationPreview?.text ?: return
        sendText(text, accessToken)
    }

    private fun sendText(text: String, accessToken: String) {
        val current = _uiState.value
        val message = text.trim()
        if (!current.isOpen || message.length !in 1..2_000 || current.isSending ||
            current.isTranslating || current.sessionExpired ||
            current.voiceInput != VoiceInputState.Idle
        ) return

        stopPlayback()
        _uiState.update { it.copy(isSending = true, error = null) }
        sendJob = viewModelScope.launch {
            try {
                val reply = repository.sendMessage(accessToken, message)
                val replyIndex = _uiState.value.messages.size + 1
                _uiState.update {
                    it.copy(
                        messages = it.messages + listOf(
                            ChatMessage(message, isUser = true),
                            reply
                        ),
                        draft = "",
                        translationPreview = null,
                        isSending = false
                    )
                }
                if (_uiState.value.autoTranslate) translateIncoming(replyIndex, accessToken)
            } catch (error: HttpException) {
                val messageText = when (error.code()) {
                    401 -> "Your session expired. Sign in again to continue."
                    429 -> "The OpenAI API quota or rate limit was reached."
                    503 -> "Chat is unavailable. Check the Flask configuration."
                    504 -> "The AI service took too long. Try again."
                    else -> "Chat request failed (HTTP ${error.code()})."
                }
                showError(messageText, sessionExpired = error.code() == 401)
            } catch (_: IOException) {
                showError("Could not reach Flask. Check the connection and try again.")
            } catch (_: JsonParseException) {
                showError("Flask returned an invalid chat response.")
            }
        }
    }

    fun toggleRecording(accessToken: String) {
        val current = _uiState.value
        if (current.isTranslating || current.translationPreview != null) return
        if (!current.isOpen || current.isSending || current.sessionExpired) return

        when (current.voiceInput) {
            VoiceInputState.Idle -> {
                stopPlayback()
                startRecording(accessToken)
            }
            VoiceInputState.Recording -> stopAndTranscribe(accessToken)
            VoiceInputState.Transcribing -> Unit
        }
    }

    fun cancelRecording() {
        if (_uiState.value.voiceInput != VoiceInputState.Recording) return
        recordingTimer?.cancel()
        recorder.cancel()
        _uiState.update { it.copy(voiceInput = VoiceInputState.Idle) }
    }

    fun reportMicrophonePermissionDenied() {
        showError("Allow microphone access to record a message.")
    }

    private fun startRecording(accessToken: String) {
        try {
            recorder.start()
        } catch (_: Exception) {
            showError("Could not start recording. Check microphone access and try again.")
            return
        }

        _uiState.update { it.copy(voiceInput = VoiceInputState.Recording, error = null) }
        recordingTimer = viewModelScope.launch {
            delay(30_000)
            stopAndTranscribe(accessToken)
        }
    }

    private fun stopAndTranscribe(accessToken: String) {
        recordingTimer?.cancel()

        val recording = try {
            recorder.stop()
        } catch (_: Exception) {
            showError("Could not save the recording. Try speaking for at least one second.")
            return
        }

        _uiState.update { it.copy(voiceInput = VoiceInputState.Transcribing) }
        transcriptionJob = viewModelScope.launch {
            try {
                val transcript = speechRepository.transcribe(accessToken, recording)
                _uiState.update {
                    val draft = if (it.draft.isBlank()) transcript
                    else "${it.draft.trimEnd()} $transcript"
                    it.copy(draft = draft, voiceInput = VoiceInputState.Idle)
                }
            } catch (error: HttpException) {
                val message = when (error.code()) {
                    401 -> "Your session expired. Sign in again to continue."
                    413 -> "The recording is too large. Try a shorter recording."
                    422 -> "Could not transcribe the recording. Try speaking clearly."
                    429 -> "The OpenAI API quota or rate limit was reached."
                    504 -> "Transcription took too long. Try a shorter recording."
                    else -> "Transcription failed (HTTP ${error.code()})."
                }
                showError(message, sessionExpired = error.code() == 401)
            } catch (_: IOException) {
                showError("Could not reach Flask. Check the connection and try again.")
            } catch (_: JsonParseException) {
                showError("Flask returned an invalid transcription.")
            } finally {
                recording.delete()
            }
        }
    }

    fun toggleReplyPlayback(messageIndex: Int, accessToken: String) {
        val current = _uiState.value
        if (current.isTranslating || current.translationPreview != null) return
        val reply = current.messages.getOrNull(messageIndex) ?: return
        if (reply.isUser || !current.isOpen || current.isSending ||
            current.sessionExpired || current.voiceInput != VoiceInputState.Idle
        ) return

        val stopOnly = current.playback?.messageIndex == messageIndex
        stopPlayback()
        if (stopOnly) return

        _uiState.update { it.copy(playback = ReplyPlayback(messageIndex), error = null) }
        playbackJob = viewModelScope.launch {
            var download: File? = null
            try {
                val file = File.createTempFile(
                    "reply_", ".wav", getApplication<Application>().cacheDir
                )
                download = file
                speechRepository.synthesize(accessToken, reply.text, file)

                playbackFile = file
                download = null
                speechPlayer.play(
                    file = file,
                    onStarted = {
                        _uiState.update {
                            it.copy(playback = ReplyPlayback(messageIndex, isPlaying = true))
                        }
                    },
                    onEnded = ::stopPlayback,
                    onError = {
                        stopPlayback()
                        showError("Could not play the generated audio.")
                    }
                )
            } catch (error: HttpException) {
                stopPlayback()
                val message = when (error.code()) {
                    401 -> "Your session expired. Sign in again to continue."
                    429 -> "The OpenAI API quota or rate limit was reached."
                    504 -> "Speech generation took too long. Try again."
                    else -> "Speech generation failed (HTTP ${error.code()})."
                }
                showError(message, sessionExpired = error.code() == 401)
            } catch (_: IOException) {
                stopPlayback()
                showError("Could not download the reply audio. Try again.")
            } finally {
                download?.delete()
            }
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        speechPlayer.stop()
        playbackFile?.delete()
        playbackFile = null
        _uiState.update { it.copy(playback = null) }
    }
    fun reset() {
        sendJob?.cancel()
        sendJob = null
        stopPlayback()
        cancelRecording()
        transcriptionJob?.cancel()
        translationJob?.cancel()
        _uiState.value = ChatUiState()
    }

    override fun onCleared() {
        stopPlayback()
        recorder.cancel()
        super.onCleared()
    }

    private fun showError(message: String, sessionExpired: Boolean = false) {
        _uiState.update {
            it.copy(
                isSending = false,
                isTranslating = false,
                translationPreview = if (sessionExpired) null else it.translationPreview,
                voiceInput = VoiceInputState.Idle,
                error = message,
                sessionExpired = sessionExpired
            )
        }
    }
}
