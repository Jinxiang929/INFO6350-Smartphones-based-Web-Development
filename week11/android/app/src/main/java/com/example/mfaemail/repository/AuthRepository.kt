package com.example.mfaemail.repository

import com.example.mfaemail.model.AuthResult
import com.example.mfaemail.model.LoginRequest
import com.example.mfaemail.model.OtpChallenge
import com.example.mfaemail.model.VerifyOtpRequest
import com.example.mfaemail.network.AuthApi
import com.example.mfaemail.network.RetrofitClient
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.net.SocketTimeoutException
import retrofit2.Response

class AuthRepository(
    private val api: AuthApi = RetrofitClient.authApi,
) {
    private val gson = Gson()

    suspend fun login(email: String, password: String): AuthResult<OtpChallenge> =
        executeRequest({ api.login(LoginRequest(email, password)) }) { body ->
            val challengeId = body.challengeId
            val expiresIn = body.expiresIn
            if (
                body.status == "otp_required" &&
                !challengeId.isNullOrBlank() &&
                expiresIn != null &&
                expiresIn > 0
            ) {
                OtpChallenge(challengeId, expiresIn)
            } else {
                null
            }
        }

    suspend fun verifyOtp(challengeId: String, code: String): AuthResult<Unit> =
        executeRequest({ api.verifyOtp(VerifyOtpRequest(challengeId, code)) }) { body ->
            if (body.status == "email_verified") Unit else null
        }

    private suspend fun <Body, Value : Any> executeRequest(
        call: suspend () -> Response<Body>,
        mapSuccess: (Body) -> Value?,
    ): AuthResult<Value> {
        return try {
            val response = call()
            if (!response.isSuccessful) {
                return httpFailure(response)
            }

            val value = response.body()?.let(mapSuccess)
            if (value != null) AuthResult.Success(value) else invalidResponse()
        } catch (_: SocketTimeoutException) {
            AuthResult.Failure("The request timed out. Please try again.")
        } catch (_: JsonParseException) {
            invalidResponse()
        } catch (_: MalformedJsonException) {
            invalidResponse()
        } catch (_: IOException) {
            AuthResult.Failure("Could not read the server response. Check Flask and ADB port forwarding.")
        }
    }

    private fun httpFailure(response: Response<*>): AuthResult.Failure {
        val message = try {
            response.errorBody()?.use { body ->
                gson.fromJson(body.charStream(), ApiErrorBody::class.java)?.error?.trim()
            }
        } catch (_: JsonParseException) {
            null
        }

        return AuthResult.Failure(
            message = message?.takeIf { it.isNotEmpty() } ?: "Request failed (HTTP \${response.code()}).",
            httpStatus = response.code(),
        )
    }

    private fun invalidResponse() = AuthResult.Failure("The server returned an invalid authentication response.")

    private data class ApiErrorBody(val error: String?)
}