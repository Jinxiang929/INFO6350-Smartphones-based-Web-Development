package com.example.oneconnect.network

import com.example.oneconnect.model.LoginRequest
import com.example.oneconnect.model.LoginResponse
import retrofit2.http.Body
import retrofit2.http.POST
import com.example.oneconnect.model.VerifyOtpRequest
import com.example.oneconnect.model.VerifyOtpResponse
import com.example.oneconnect.model.GoogleLoginRequest
import com.example.oneconnect.model.GoogleNonceResponse

interface AuthApi {
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @POST("api/auth/verify-otp")
    suspend fun verifyOtp(@Body request: VerifyOtpRequest): VerifyOtpResponse

    @POST("api/auth/google/nonce")
    suspend fun createGoogleNonce(): GoogleNonceResponse

    @POST("api/auth/google")
    suspend fun loginWithGoogle(@Body request: GoogleLoginRequest): LoginResponse
    companion object {
        fun create(): AuthApi = RetrofitClient.instance.create(AuthApi::class.java)
    }
}