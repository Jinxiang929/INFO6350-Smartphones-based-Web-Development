package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

class LoginRequest(val email: String, val password: String)

class LoginResponse(
    val status: String?,
    val email: String?,
    @SerializedName("challenge_id") val challengeId: String?,
    @SerializedName("resend_token") val resendToken: String?,
    @SerializedName("email_sent") val emailSent: Boolean?,
    @SerializedName("resend_after_seconds") val resendAfterSeconds: Int?
)

class ResendOtpResponse(
    @SerializedName("resend_after_seconds") val resendAfterSeconds: Int?,
    @SerializedName("resends_remaining") val resendsRemaining: Int?
)

class VerifyOtpRequest(
    @SerializedName("challenge_id") val challengeId: String,
    val code: String
)

class VerifyOtpResponse(
    val email: String?,
    @SerializedName("access_token") val accessToken: String?
)

class GoogleNonceResponse(
    val nonce: String?,
    @SerializedName("server_client_id") val serverClientId: String?
)

class GoogleLoginRequest(
    @SerializedName("id_token") val idToken: String
)
