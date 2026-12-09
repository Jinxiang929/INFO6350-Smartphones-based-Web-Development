package com.example.mfaemail.model

import com.google.gson.annotations.SerializedName

class LoginRequest(
    val email: String,
    val password: String,
)

data class LoginResponse(
    val status: String?,
    @SerializedName("challenge_id")
    val challengeId: String?,
    @SerializedName("expires_in")
    val expiresIn: Int?,
)

class VerifyOtpRequest(
    @SerializedName("challenge_id")
    val challengeId: String,
    val code: String,
)

data class VerifyOtpResponse(
    val status: String?,
)