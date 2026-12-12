package com.example.oneconnect.repository

import com.example.oneconnect.model.ChatMessage
import com.example.oneconnect.model.ChatRequest
import com.example.oneconnect.network.ChatApi
import com.google.gson.JsonParseException
import com.example.oneconnect.model.TranslationLanguage
import com.example.oneconnect.model.TranslationRequest

class ChatRepository(private val api: ChatApi = ChatApi.create()) {
    suspend fun sendMessage(accessToken: String, message: String): ChatMessage {
        val response = api.sendMessage("Bearer $accessToken", ChatRequest(message))
        val reply = response.reply?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw JsonParseException("Missing chat reply.")
        return ChatMessage(
            text = reply,
            isUser = false,
            bookingStoreId = response.bookingStoreId?.trim()?.takeIf { it.isNotEmpty() },
            viewAppointments = response.viewAppointments == true
        )
    }

    suspend fun translate(
        accessToken: String,
        text: String,
        language: TranslationLanguage
    ): String {
        val request = TranslationRequest(text = text, targetLanguage = language.code)
        val response = api.translate("Bearer $accessToken", request)
        return response.translatedText?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw JsonParseException("Missing translated text.")
    }
}
