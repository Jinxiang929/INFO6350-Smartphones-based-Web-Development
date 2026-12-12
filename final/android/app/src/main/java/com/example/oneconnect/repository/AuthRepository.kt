package com.example.oneconnect.repository

import com.example.oneconnect.model.LoginRequest
import com.example.oneconnect.model.LoginResponse
import com.example.oneconnect.network.AuthApi
import com.example.oneconnect.model.VerifyOtpRequest
import com.example.oneconnect.model.VerifyOtpResponse
import com.example.oneconnect.model.GoogleLoginRequest
import com.example.oneconnect.model.GoogleNonceResponse

class AuthRepository(private val api: AuthApi = AuthApi.create()) {
    suspend fun login(email: String, password: String): LoginResponse =
        api.login(LoginRequest(email, password))
    suspend fun verifyCode(challengeId: String, code: String): VerifyOtpResponse =
        api.verifyOtp(VerifyOtpRequest(challengeId, code))
    suspend fun createGoogleNonce(): GoogleNonceResponse = api.createGoogleNonce()

    suspend fun loginWithGoogle(idToken: String): LoginResponse =
        api.loginWithGoogle(GoogleLoginRequest(idToken))
}

