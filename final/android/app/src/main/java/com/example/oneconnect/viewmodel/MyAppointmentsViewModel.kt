package com.example.oneconnect.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.model.BookingPayment
import com.example.oneconnect.model.MyAppointment
import com.example.oneconnect.repository.BookingRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class AppointmentQrState(
    val appointment: MyAppointment,
    val image: Bitmap? = null,
    val loading: Boolean = true,
    val error: String? = null
)

data class AppointmentCheckout(
    val appointment: MyAppointment,
    val clientSecret: String? = null,
    val sheetPresented: Boolean = false
)

data class VerifiedAppointmentPayment(
    val appointment: MyAppointment,
    val payment: BookingPayment
)

data class MyAppointmentsState(
    val isOpen: Boolean = false,
    val loading: Boolean = false,
    val appointments: List<MyAppointment> = emptyList(),
    val qr: AppointmentQrState? = null,
    val checkout: AppointmentCheckout? = null,
    val cancelingBookingId: Long? = null,
    val awaitingVerification: MyAppointment? = null,
    val verifiedPayment: VerifiedAppointmentPayment? = null,
    val error: String? = null,
    val sessionExpired: Boolean = false
) {
    val actionBusy: Boolean get() = checkout != null || cancelingBookingId != null
}

class MyAppointmentsViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val state = MutableStateFlow(MyAppointmentsState())
    val uiState = state.asStateFlow()
    private var appointmentsJob: Job? = null
    private var qrJob: Job? = null
    private var paymentJob: Job? = null
    private var cancellationJob: Job? = null

    fun open(token: String) {
        if (state.value.isOpen) return
        state.value = MyAppointmentsState(isOpen = true)
        refresh(token)
    }

    fun close() {
        appointmentsJob?.cancel()
        paymentJob?.cancel()
        cancellationJob?.cancel()
        closeQr()
        state.value = MyAppointmentsState()
    }

    fun refresh(token: String) {
        val current = state.value
        if (!current.isOpen || current.loading || current.sessionExpired || current.actionBusy) return
        current.awaitingVerification?.let {
            verifyPayment(token, it)
            return
        }
        state.value = current.copy(loading = true, error = null)

        appointmentsJob = viewModelScope.launch {
            try {
                val appointments = repository.myAppointments(token)
                state.update { it.copy(loading = false, appointments = appointments) }
            } catch (error: HttpException) {
                if (error.code() == 401) expireSession()
                else listError("Could not load appointments (HTTP ${error.code()}).")
            } catch (_: IOException) {
                listError("Could not reach OneConnect. Tap Refresh to retry.")
            } catch (_: JsonParseException) {
                listError("The appointment list could not be read.")
            }
        }
    }

    fun cancelAppointment(token: String, bookingId: Long) {
        val current = state.value
        val appointment = current.appointments.firstOrNull { it.bookingId == bookingId } ?: return
        if (!current.isOpen || current.loading || current.sessionExpired || current.actionBusy ||
            current.awaitingVerification != null || appointment.isPaid ||
            (appointment.isCanceled && appointment.cancellationSheetSynced)
        ) return

        state.update { it.copy(cancelingBookingId = bookingId, error = null) }
        cancellationJob = viewModelScope.launch {
            try {
                val result = repository.cancelAppointment(token, bookingId)
                state.update { currentState ->
                    currentState.copy(
                        cancelingBookingId = null,
                        appointments = currentState.appointments.map {
                            if (it.bookingId == bookingId) it.copy(
                                status = result.status,
                                cancellationSheetSynced = result.cancellationSheetSynced
                            ) else it
                        }
                    )
                }
            } catch (error: HttpException) {
                if (error.code() == 401) {
                    expireSession()
                } else if (error.code() == 409) {
                    cancellationError("This appointment could not be canceled. Refresh to check its payment status.")
                } else {
                    cancellationError("Could not cancel the appointment (HTTP ${error.code()}). Try again.")
                }
            } catch (_: IOException) {
                cancellationError("Could not reach OneConnect. Try again.")
            } catch (_: JsonParseException) {
                cancellationError("The cancellation response could not be read. Tap Refresh to check.")
            }
        }
    }

    private fun cancellationError(message: String) {
        state.update { it.copy(cancelingBookingId = null, error = message) }
    }

    fun pay(token: String, appointment: MyAppointment) {
        val current = state.value
        if (!current.isOpen || current.loading || current.sessionExpired ||
            current.actionBusy || current.awaitingVerification != null || appointment.isPaid || appointment.isCanceled
        ) return

        state.update { it.copy(checkout = AppointmentCheckout(appointment), error = null) }
        runPaymentRequest {
            val payment = repository.paymentIntent(token, appointment.bookingId)
            when (payment.status) {
                "paid" -> finishPayment(token, appointment, payment)
                "processing" -> confirmPayment(token, appointment)
                else -> {
                    val secret = payment.clientSecret
                    if (secret.isNullOrBlank()) {
                        reportPaymentError("OneConnect could not open the payment form.")
                    } else {
                        state.update { it.copy(checkout = AppointmentCheckout(appointment, secret)) }
                    }
                }
            }
        }
    }

    fun paymentSheetPresented() {
        state.update { current ->
            current.copy(checkout = current.checkout?.copy(clientSecret = null, sheetPresented = true))
        }
    }

    fun completePayment(token: String) {
        val checkout = state.value.checkout ?: return
        if (!checkout.sheetPresented) return
        verifyPayment(token, checkout.appointment)
    }

    fun cancelPayment() {
        state.update { it.copy(checkout = null) }
    }

    fun reportPaymentError(message: String) {
        state.update { it.copy(checkout = null, error = message) }
    }

    private fun verifyPayment(token: String, appointment: MyAppointment) {
        state.update {
            it.copy(checkout = AppointmentCheckout(appointment), error = null)
        }
        runPaymentRequest { confirmPayment(token, appointment) }
    }

    private suspend fun confirmPayment(token: String, appointment: MyAppointment) {
        state.update { it.copy(awaitingVerification = appointment) }

        repeat(4) { attempt ->
            val payment = repository.refreshPayment(token, appointment.bookingId)
            if (payment.status == "paid") {
                finishPayment(token, appointment, payment)
                return
            }
            if (payment.status == "canceled") {
                state.update { it.copy(checkout = null, awaitingVerification = null) }
                refresh(token)
                return
            }
            if (attempt < 3) delay(1_500L)
        }

        reportPaymentError("Payment is still being verified. Tap Refresh to check again.")
    }

    private fun finishPayment(token: String, appointment: MyAppointment, payment: BookingPayment) {
        val paid = appointment.copy(paymentStatus = "paid")
        state.update { current ->
            current.copy(
                appointments = current.appointments.map {
                    if (it.bookingId == paid.bookingId) paid else it
                },
                checkout = null,
                awaitingVerification = null,
                verifiedPayment = VerifiedAppointmentPayment(paid, payment.copy(clientSecret = null)),
                error = null
            )
        }
        openQr(token, paid)
    }

    private fun runPaymentRequest(request: suspend () -> Unit) {
        paymentJob = viewModelScope.launch {
            try {
                request()
            } catch (error: HttpException) {
                if (error.code() == 401) expireSession()
                else paymentRequestError("Payment request failed (HTTP ${error.code()}). Try again.")
            } catch (_: IOException) {
                paymentRequestError("Could not reach OneConnect. Please try again.")
            } catch (_: JsonParseException) {
                paymentRequestError("The payment response could not be read.")
            }
        }
    }

    private fun paymentRequestError(message: String) {
        val retryMessage = if (state.value.awaitingVerification == null) message
        else "Could not verify the payment. Tap Refresh to check again."
        reportPaymentError(retryMessage)
    }

    fun openQr(token: String, appointment: MyAppointment) {
        val current = state.value
        if (!current.isOpen || current.sessionExpired || !appointment.isPaid || appointment.isCanceled) return
        if (current.qr?.loading == true && current.qr.appointment.bookingId == appointment.bookingId) return

        qrJob?.cancel()
        val loading = AppointmentQrState(appointment)
        state.update { it.copy(qr = loading) }
        qrJob = viewModelScope.launch {
            try {
                val image = repository.checkInQr(token, appointment.bookingId)
                finishQr(loading, loading.copy(image = image, loading = false))
            } catch (error: HttpException) {
                if (error.code() == 401) expireSession()
                else finishQr(
                    loading,
                    loading.copy(loading = false, error = "Could not load the QR code (HTTP ${error.code()}).")
                )
            } catch (_: IOException) {
                finishQr(
                    loading,
                    loading.copy(loading = false, error = "Could not load the QR code. Please retry.")
                )
            }
        }
    }

    fun refreshQr(token: String) {
        state.value.qr?.let { openQr(token, it.appointment) }
    }

    fun closeQr() {
        qrJob?.cancel()
        qrJob = null
        state.update { it.copy(qr = null) }
    }

    private fun finishQr(loading: AppointmentQrState, result: AppointmentQrState) {
        state.update { if (it.qr === loading) it.copy(qr = result) else it }
    }

    private fun listError(message: String) {
        state.update { it.copy(loading = false, error = message) }
    }

    private fun expireSession() {
        appointmentsJob?.cancel()
        paymentJob?.cancel()
        cancellationJob?.cancel()
        closeQr()
        state.update {
            it.copy(
                loading = false, sessionExpired = true, appointments = emptyList(),
                checkout = null, cancelingBookingId = null, awaitingVerification = null, verifiedPayment = null
            )
        }
    }
}
