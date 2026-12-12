package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

data class MyAppointment(
    @SerializedName("booking_id") val bookingId: Long,
    val store: String,
    val service: String,
    val date: String,
    val time: String,
    @SerializedName("time_zone") val timeZone: String,
    @SerializedName("payment_status") val paymentStatus: String,
    val status: String = "confirmed",
    @SerializedName("cancellation_sheet_synced") val cancellationSheetSynced: Boolean = true
) {
    val isPaid: Boolean get() = paymentStatus == "paid"
    val isCanceled: Boolean get() = status == "canceled"
}

data class AppointmentCancellation(
    val status: String,
    @SerializedName("cancellation_sheet_synced") val cancellationSheetSynced: Boolean
)
