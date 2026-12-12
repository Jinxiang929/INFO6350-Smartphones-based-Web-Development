package com.example.oneconnect.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.oneconnect.model.BookingRequest
import com.example.oneconnect.network.BookingApi
import com.example.oneconnect.network.RetrofitClient
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BookingRepository {
    private val api = RetrofitClient.instance.create(BookingApi::class.java)

    suspend fun myAppointments(token: String) = api.myAppointments("Bearer $token")

    suspend fun options(token: String, storeId: String) = api.options("Bearer $token", storeId)

    suspend fun book(token: String, request: BookingRequest) =
        api.book("Bearer $token", request)

    suspend fun cancelAppointment(token: String, bookingId: Long) =
        api.cancelAppointment("Bearer $token", bookingId)

    suspend fun paymentIntent(token: String, bookingId: Long) =
        api.paymentIntent("Bearer $token", bookingId)

    suspend fun refreshPayment(token: String, bookingId: Long) =
        api.refreshPayment("Bearer $token", bookingId)

    suspend fun checkInQr(token: String, bookingId: Long): Bitmap =
        withContext(Dispatchers.IO) {
            api.checkInQr("Bearer $token", bookingId).use { body ->
                BitmapFactory.decodeStream(body.byteStream())
                    ?: throw IOException("Invalid QR code image.")
            }
        }
}
