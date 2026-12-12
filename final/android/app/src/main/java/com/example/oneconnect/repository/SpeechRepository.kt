package com.example.oneconnect.repository

import com.example.oneconnect.network.SpeechApi
import com.google.gson.JsonParseException
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import com.example.oneconnect.model.SpeechRequest
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SpeechRepository(private val api: SpeechApi = SpeechApi.create()) {
    suspend fun transcribe(accessToken: String, recording: File): String {
        val body = recording.asRequestBody("audio/mp4".toMediaType())
        val audio = MultipartBody.Part.createFormData("audio", "recording.m4a", body)
        val result = api.transcribe("Bearer $accessToken", audio)
        return result.text?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw JsonParseException("Missing transcription text.")
    }
    suspend fun synthesize(accessToken: String, text: String, destination: File) {
        api.synthesize("Bearer $accessToken", SpeechRequest(text)).use { response ->
            withContext(Dispatchers.IO) {
                val contentType = response.contentType()
                if (contentType?.type != "audio" || contentType.subtype != "wav") {
                    throw IOException("Flask did not return WAV audio.")
                }

                val bytes = response.bytes()
                if (bytes.isEmpty()) throw IOException("Flask returned empty audio.")

                destination.writeBytes(bytes)
            }
        }
    }
}