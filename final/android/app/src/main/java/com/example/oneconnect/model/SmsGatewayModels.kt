package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

enum class SmsSandboxLine(val number: String) {
    A("+12025550101"),
    B("+12025550102");

    val peer: SmsSandboxLine
        get() = if (this == A) B else A
}

data class SmsGatewayRequest(
    @SerializedName("request_id") val requestId: String,
    @SerializedName("from_number") val fromNumber: String,
    @SerializedName("to_number") val toNumber: String,
    val body: String
)

data class SmsGatewayMessage(
    val id: Long,
    @SerializedName("from_number") val fromNumber: String,
    @SerializedName("to_number") val toNumber: String,
    val body: String,
    @SerializedName("is_automated") val isAutomated: Boolean = false
)