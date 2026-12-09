package com.example.mfaemail.model

data class OtpChallenge(
    val challengeId: String,
    val expiresInSeconds: Int,
)

sealed interface AuthResult<out T> {
    data class Success<T>(val value: T) : AuthResult<T>

    data class Failure(
        val message: String,
        val httpStatus: Int? = null,
    ) : AuthResult<Nothing>
}