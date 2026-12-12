package com.example.oneconnect.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.oneconnect.model.BookingReceipt
import com.example.oneconnect.model.MyAppointment
import com.example.oneconnect.notification.BookingNotifications
import com.example.oneconnect.viewmodel.AppointmentQrState
import com.example.oneconnect.viewmodel.MyAppointmentsState

@Composable
fun MyAppointmentsScreen(
    state: MyAppointmentsState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenQr: (MyAppointment) -> Unit,
    onPay: (MyAppointment) -> Unit,
    onCancel: (Long) -> Unit,
    onRefreshQr: () -> Unit,
    onCloseQr: () -> Unit,
    onSignInAgain: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val canChange = !state.sessionExpired && !state.loading &&
            !state.actionBusy && state.awaitingVerification == null
    var cancellationCandidate by rememberSaveable { mutableStateOf<Long?>(null) }

    val context = LocalContext.current.applicationContext
    val notifier = remember(context) { BookingNotifications(context) }
    LaunchedEffect(state.verifiedPayment) {
        state.verifiedPayment?.let { verified ->
            val appointment = verified.appointment
            val receipt = BookingReceipt(
                bookingId = appointment.bookingId,
                store = appointment.store,
                service = appointment.service,
                date = appointment.date,
                time = appointment.time,
                status = "confirmed"
            )
            notifier.postPaymentConfirmation(receipt, verified.payment)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onBack, enabled = !state.actionBusy) { Text("Back") }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("My Appointments", modifier = Modifier.weight(1f), style = type.headlineMedium)
            if (!state.sessionExpired) {
                TextButton(onClick = onRefresh, enabled = !state.loading && !state.actionBusy) {
                    Text("Refresh")
                }
            }
        }
        if (state.sessionExpired) {
            Text("Your session expired. Sign in again.")
            Button(onClick = onSignInAgain) { Text("Sign in again") }
        } else {
            state.error?.let { AppointmentError(it) }
            if (state.loading && state.appointments.isEmpty()) {
                Text("Loading appointments...", color = colors.onSurfaceVariant)
            } else if (state.appointments.isEmpty() && state.error == null) {
                AppointmentCard {
                    Text("No appointments yet", style = type.titleMedium)
                    Text(
                        "Choose a store in Explore to book your first appointment.",
                        color = colors.onSurfaceVariant
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.appointments, key = { it.bookingId }) { appointment ->
                    val bookingId = appointment.bookingId
                    AppointmentListCard(
                        appointment = appointment,
                        actionBusy = state.actionBusy,
                        canChange = canChange,
                        verifying = state.awaitingVerification?.bookingId == bookingId,
                        openingPayment = state.checkout?.appointment?.bookingId == bookingId,
                        canceling = state.cancelingBookingId == bookingId,
                        onOpenQr = { onOpenQr(appointment) },
                        onPay = { onPay(appointment) },
                        onRequestCancellation = { cancellationCandidate = bookingId },
                        onRetrySheetSync = { onCancel(bookingId) }
                    )
                }
            }
        }
    }

    val candidate = cancellationCandidate?.let { bookingId ->
        state.appointments.firstOrNull { it.bookingId == bookingId && !it.isPaid && !it.isCanceled }
    }
    if (candidate != null && !state.sessionExpired) {
        AlertDialog(
            onDismissRequest = { cancellationCandidate = null },
            title = { Text("Cancel booking #${candidate.bookingId}?") },
            text = { Text("The store can offer this time to another customer.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        cancellationCandidate = null
                        onCancel(candidate.bookingId)
                    },
                    enabled = canChange,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                ) {
                    Text("Cancel appointment")
                }
            },
            dismissButton = {
                TextButton(onClick = { cancellationCandidate = null }) { Text("Keep appointment") }
            }
        )
    }

    state.qr?.let { BookingQrDialog(it, onRefreshQr, onCloseQr) }
}

@Composable
private fun AppointmentListCard(
    appointment: MyAppointment,
    actionBusy: Boolean,
    canChange: Boolean,
    verifying: Boolean,
    openingPayment: Boolean,
    canceling: Boolean,
    onOpenQr: () -> Unit,
    onPay: () -> Unit,
    onRequestCancellation: () -> Unit,
    onRetrySheetSync: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val status = when {
        appointment.isCanceled -> AppointmentStatus.Canceled
        appointment.isPaid -> AppointmentStatus.Paid
        verifying -> AppointmentStatus.Processing
        else -> AppointmentStatus.Unpaid
    }

    AppointmentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Booking #${appointment.bookingId}",
                modifier = Modifier.weight(1f),
                color = colors.primary,
                style = type.labelLarge
            )
            AppointmentStatusBadge(status)
        }
        AppointmentDetails(
            service = appointment.service,
            store = appointment.store,
            date = appointment.date,
            time = appointment.time,
            timeZone = appointment.timeZone
        )

        when (status) {
            AppointmentStatus.Paid -> FilledTonalButton(
                onClick = onOpenQr,
                enabled = !actionBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Show QR code")
            }
            AppointmentStatus.Unpaid -> {
                Button(onClick = onPay, enabled = canChange, modifier = Modifier.fillMaxWidth()) {
                    Text(if (openingPayment) "Opening payment..." else "Pay with Stripe")
                }
                TextButton(
                    onClick = onRequestCancellation,
                    enabled = canChange,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(if (canceling) "Canceling..." else "Cancel appointment")
                }
            }
            AppointmentStatus.Processing -> Text(
                "Your payment is being verified. Tap Refresh to check again.",
                style = type.bodyMedium,
                color = colors.onSurfaceVariant
            )
            AppointmentStatus.Canceled -> if (!appointment.cancellationSheetSynced) {
                Text("Google Sheets update pending.", style = type.bodyMedium)
                OutlinedButton(
                    onClick = onRetrySheetSync,
                    enabled = canChange,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (canceling) "Syncing..." else "Retry Sheets sync")
                }
            }
            AppointmentStatus.Checking -> Unit
        }
    }
}

@Composable
private fun BookingQrDialog(state: AppointmentQrState, onRefresh: () -> Unit, onClose: () -> Unit) {
    val appointment = state.appointment
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = colors.surface,
        title = { Text("Appointment QR code") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Booking #${appointment.bookingId}", color = colors.primary, style = type.labelLarge)
                    Text(appointment.service, style = type.titleMedium)
                    Text(
                        "${formatBookingDate(appointment.date)} at ${formatBookingTime(appointment.time)}",
                        color = colors.onSurfaceVariant,
                        style = type.bodyMedium
                    )
                }
                AppointmentQrPanel(
                    bookingId = appointment.bookingId,
                    image = state.image,
                    loading = state.loading,
                    error = state.error
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } },
        dismissButton = {
            TextButton(onClick = onRefresh, enabled = !state.loading) { Text("Refresh QR") }
        }
    )
}
