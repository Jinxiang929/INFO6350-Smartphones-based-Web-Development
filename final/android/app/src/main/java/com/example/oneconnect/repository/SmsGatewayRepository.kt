package com.example.oneconnect.repository

import com.example.oneconnect.model.SmsGatewayMessage
import com.example.oneconnect.model.SmsGatewayRequest
import com.example.oneconnect.network.SmsGatewayApi

class SmsGatewayRepository(private val api: SmsGatewayApi = SmsGatewayApi.create()) {
    suspend fun listMessages(accessToken: String): List<SmsGatewayMessage> =
        api.listMessages("Bearer $accessToken")

    suspend fun sendMessage(
        accessToken: String,
        request: SmsGatewayRequest
    ): SmsGatewayMessage =
        api.sendMessage("Bearer $accessToken", request)
}