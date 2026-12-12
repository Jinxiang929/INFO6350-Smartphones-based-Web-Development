package com.example.oneconnect.network

import com.example.oneconnect.model.AppointmentCancellation
import com.example.oneconnect.model.BookingPayment
import com.example.oneconnect.model.BookingOptions
import com.example.oneconnect.model.BookingReceipt
import com.example.oneconnect.model.BookingRequest
import com.example.oneconnect.model.MyAppointment
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface BookingApi {
    @GET("api/bookings")
    suspend fun myAppointments(@Header("Authorization") authorization: String): List<MyAppointment>

    @GET("api/bookings/options")
    suspend fun options(
        @Header("Authorization") authorization: String,
        @Query("store_id") storeId: String
    ): BookingOptions

    @POST("api/bookings/{id}/cancel")
    suspend fun cancelAppointment(
        @Header("Authorization") authorization: String,
        @Path("id") bookingId: Long
    ): AppointmentCancellation

    @POST("api/bookings/{id}/payment-intent")
    suspend fun paymentIntent(
        @Header("Authorization") authorization: String,
        @Path("id") bookingId: Long
    ): BookingPayment

    @POST("api/bookings/{id}/payment-status")
    suspend fun refreshPayment(
        @Header("Authorization") authorization: String,
        @Path("id") bookingId: Long
    ): BookingPayment

    @GET("api/bookings/{id}/qr")
    suspend fun checkInQr(
        @Header("Authorization") authorization: String,
        @Path("id") bookingId: Long
    ): ResponseBody

    @POST("api/bookings")
    suspend fun book(
        @Header("Authorization") authorization: String,
        @Body request: BookingRequest
    ): BookingReceipt
}
