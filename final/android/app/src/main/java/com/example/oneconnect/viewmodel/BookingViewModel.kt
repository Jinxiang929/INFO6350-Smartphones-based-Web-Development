package com.example.oneconnect.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.model.BookingOptions
import com.example.oneconnect.model.BookingPayment
import com.example.oneconnect.model.BookingReceipt
import com.example.oneconnect.model.BookingRequest
import com.example.oneconnect.repository.BookingRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class BookingState(
    val isOpen: Boolean = false,
    val storeId: String? = null,
    val options: BookingOptions? = null,
    val serviceId: String? = null,
    val date: String? = null,
    val time: String? = null,
    val receipt: BookingReceipt? = null,
    val payment: BookingPayment? = null,
    val paymentClientSecret: String? = null,
    val checkInQr: Bitmap? = null,
    val qrError: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val sessionExpired: Boolean = false
)

class BookingViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val state = MutableStateFlow(BookingState())
    val uiState = state.asStateFlow()
    private var requestJob: Job? = null

    fun open(storeId: String, token: String) {
        if (state.value.busy) return
        state.value = BookingState(isOpen = true, storeId = storeId)
        runRequest {
            val options = repository.options(token, storeId)
            if (options.storeId != storeId) {
                state.value.copy(error = "Could not load the selected store. Try again.")
            } else {
                state.value.copy(options = options)
            }
        }
    }

    fun reload(token: String) {
        state.value.storeId?.let { open(it, token) }
    }

    fun close() {
        if (!state.value.busy) state.value = BookingState()
    }

    fun resetSession() {
        requestJob?.cancel()
        requestJob = null
        state.value = BookingState()
    }

    fun selectService(id: String) = edit { it.copy(serviceId = id) }
    fun selectDate(date: String) = edit { it.copy(date = date, time = null) }
    fun selectTime(time: String) = edit { it.copy(time = time) }

    fun submit(token: String) {
        val current = state.value
        val storeId = current.options?.storeId ?: return
        val serviceId = current.serviceId ?: return
        val date = current.date ?: return
        val time = current.time ?: return
        if (current.busy || current.sessionExpired || current.receipt != null) return

        runRequest {
            val receipt = repository.book(token, BookingRequest(storeId, serviceId, date, time))
            state.value.copy(receipt = receipt)
        }
    }

    fun pay(token: String) = loadPayment(token, prepareIntent = true)

    fun refreshPayment(token: String) = loadPayment(token, prepareIntent = false)

    fun consumePaymentClientSecret() {
        state.value = state.value.copy(paymentClientSecret = null)
    }

    fun reportPaymentSheetFailure(message: String) {
        state.value = state.value.copy(paymentClientSecret = null, error = message)
    }

    private fun loadPayment(token: String, prepareIntent: Boolean) {
        val current = state.value
        val bookingId = current.receipt?.bookingId ?: return
        if (current.busy || current.sessionExpired) return

        runRequest {
            val payment = if (prepareIntent) {
                repository.paymentIntent(token, bookingId)
            } else {
                repository.refreshPayment(token, bookingId)
            }
            val updated = state.value.copy(
                payment = payment.copy(clientSecret = null),
                paymentClientSecret = payment.clientSecret,
                checkInQr = null,
                qrError = null
            )
            state.value = updated

            if (payment.status == "paid") {
                loadCheckInQr(token, bookingId)
            } else {
                updated
            }
        }
    }

    private suspend fun loadCheckInQr(token: String, bookingId: Long): BookingState {
        return try {
            state.value.copy(checkInQr = repository.checkInQr(token, bookingId))
        } catch (error: HttpException) {
            if (error.code() == 401) throw error
            state.value.copy(qrError = "Could not load the QR code. Tap Refresh payment.")
        } catch (_: IOException) {
            state.value.copy(qrError = "Could not load the QR code. Tap Refresh payment.")
        }
    }

    private fun edit(change: (BookingState) -> BookingState) {
        val current = state.value
        if (!current.busy && !current.sessionExpired && current.receipt == null) {
            state.value = change(current).copy(error = null)
        }
    }

    private fun runRequest(request: suspend () -> BookingState) {
        state.value = state.value.copy(busy = true, error = null)
        requestJob = viewModelScope.launch {
            try {
                state.value = request()
            } catch (error: HttpException) {
                state.value = state.value.copy(
                    sessionExpired = error.code() == 401,
                    error = when (error.code()) {
                        401 -> "Your session expired. Sign in again."
                        400 -> "This selection is no longer valid. Reopen the booking screen."
                        409 -> if (state.value.receipt == null) {
                            "That store is already booked at this time. Choose another time."
                        } else {
                            "Refresh payment status, then try Pay again if unpaid."
                        }
                        503 -> if (state.value.receipt == null) {
                            "Could not confirm the booking. Retry the same selection."
                        } else {
                            "The payment service is unavailable. Please retry."
                        }
                        else -> "Request failed (HTTP ${error.code()})."
                    }
                )
            } catch (_: IOException) {
                state.value = state.value.copy(error = "Could not reach the server. Retry the same selection.")
            } catch (_: JsonParseException) {
                state.value = state.value.copy(error = "The server returned an invalid response.")
            } finally {
                if (isActive) state.value = state.value.copy(busy = false)
            }
        }
    }
}
