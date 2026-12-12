package com.example.oneconnect.network

import com.example.oneconnect.model.SmsGatewayMessage
import com.example.oneconnect.model.SmsGatewayRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface SmsGatewayApi {
    @GET("api/sms/messages")
    suspend fun listMessages(
        @Header("Authorization") authorization: String
    ): List<SmsGatewayMessage>

    @POST("api/sms/messages")
    suspend fun sendMessage(
        @Header("Authorization") authorization: String,
        @Body request: SmsGatewayRequest
    ): SmsGatewayMessage

    companion object {
        fun create(): SmsGatewayApi =
            RetrofitClient.instance.create(SmsGatewayApi::class.java)
    }
}