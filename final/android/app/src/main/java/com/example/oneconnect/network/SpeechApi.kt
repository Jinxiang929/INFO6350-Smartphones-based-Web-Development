package com.example.oneconnect.network

import com.example.oneconnect.model.TranscriptionResponse
import okhttp3.MultipartBody
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import com.example.oneconnect.model.SpeechRequest
import okhttp3.ResponseBody
import retrofit2.http.Body

interface SpeechApi {
    @Multipart
    @POST("api/speech/transcribe")
    suspend fun transcribe(
        @Header("Authorization") authorization: String,
        @Part audio: MultipartBody.Part
    ): TranscriptionResponse

    @POST("api/speech/synthesize")
    suspend fun synthesize(
        @Header("Authorization") authorization: String,
        @Body request: SpeechRequest
    ): ResponseBody
    companion object {
        fun create(): SpeechApi = RetrofitClient.speechInstance.create(SpeechApi::class.java)
    }
}