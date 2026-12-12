package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

data class ChatRequest(val message: String)

data class ChatResponse(
    val reply: String?,
    @SerializedName("booking_store_id") val bookingStoreId: String? = null,
    @SerializedName("view_appointments") val viewAppointments: Boolean? = null
)

data class ChatMessage(
    val text: String,
    val isUser: Boolean,
    val translation: MessageTranslation? = null,
    val bookingStoreId: String? = null,
    val viewAppointments: Boolean = false
)
