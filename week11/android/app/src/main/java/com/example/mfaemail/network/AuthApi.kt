package com.example.mfaemail.network

import com.example.mfaemail.model.LoginRequest
import com.example.mfaemail.model.LoginResponse
import com.example.mfaemail.model.VerifyOtpRequest
import com.example.mfaemail.model.VerifyOtpResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface AuthApi {
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): Response<LoginResponse>

    @POST("api/auth/verify-otp")
    suspend fun verifyOtp(@Body request: VerifyOtpRequest): Response<VerifyOtpResponse>
}