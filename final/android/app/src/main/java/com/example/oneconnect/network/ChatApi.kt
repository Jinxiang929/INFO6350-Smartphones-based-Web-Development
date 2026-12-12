package com.example.oneconnect.network

import com.example.oneconnect.model.ChatRequest
import com.example.oneconnect.model.ChatResponse
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import com.example.oneconnect.model.TranslationRequest
import com.example.oneconnect.model.TranslationResponse

interface ChatApi {
    @POST("api/chat")
    suspend fun sendMessage(
        @Header("Authorization") authorization: String,
        @Body request: ChatRequest
    ): ChatResponse

    @POST("api/translate")
    suspend fun translate(
        @Header("Authorization") authorization: String,
        @Body request: TranslationRequest
    ): TranslationResponse
    companion object {
        fun create(): ChatApi = RetrofitClient.instance.create(ChatApi::class.java)
    }
}