package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

data class BookingService(val id: String, val name: String)

data class BookingOptions(
    @SerializedName("store_id") val storeId: String,
    val store: String,
    @SerializedName("time_zone") val timeZone: String,
    val services: List<BookingService>,
    val dates: List<String>,
    val times: List<String>
)

data class BookingRequest(
    @SerializedName("store_id") val storeId: String,
    @SerializedName("service_id") val serviceId: String,
    val date: String,
    val time: String
)

data class BookingReceipt(
    @SerializedName("booking_id") val bookingId: Long,
    val store: String,
    val service: String,
    val date: String,
    val time: String,
    val status: String
)

data class BookingPayment(
    val status: String,
    @SerializedName("client_secret") val clientSecret: String? = null,
    @SerializedName("sheet_synced") val sheetSynced: Boolean = false,
    @SerializedName("amount_minor") val amountMinor: Long? = null,
    val currency: String? = null
)
