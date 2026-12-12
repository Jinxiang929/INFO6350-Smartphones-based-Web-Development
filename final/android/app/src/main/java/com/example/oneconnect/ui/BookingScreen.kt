package com.example.oneconnect.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.oneconnect.viewmodel.BookingState
import java.math.BigDecimal
import java.util.Locale

@Composable
fun BookingScreen(
    state: BookingState,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onService: (String) -> Unit,
    onDate: (String) -> Unit,
    onTime: (String) -> Unit,
    onBook: () -> Unit,
    onPay: () -> Unit,
    onRefreshPayment: () -> Unit,
    onSignInAgain: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val receipt = state.receipt
    val options = state.options

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack, enabled = !state.busy) { Text("Back") }
        Text(
            text = when {
                receipt == null -> "Book an appointment"
                state.payment?.status == "canceled" -> "Appointment details"
                else -> "Booking confirmed"
            },
            style = type.headlineMedium
        )
        state.error?.let { AppointmentError(it) }

        when {
            state.sessionExpired -> Button(onClick = onSignInAgain) { Text("Sign in again") }
            receipt != null -> {
                val timeZone = options?.timeZone
                AppointmentCard {
                    Text("Booking #${receipt.bookingId}", style = type.labelLarge, color = colors.primary)
                    AppointmentDetails(
                        service = receipt.service,
                        store = receipt.store,
                        date = receipt.date,
                        time = receipt.time,
                        timeZone = timeZone
                    )
                }
                BookingPaymentCard(state, onPay, onRefreshPayment)
                if (state.payment?.status == "paid") {
                    AppointmentCard {
                        Text("Booking QR code", style = type.titleMedium)
                        AppointmentQrPanel(
                            bookingId = receipt.bookingId,
                            image = state.checkInQr,
                            loading = state.busy,
                            error = state.qrError
                        )
                    }
                }
                OutlinedButton(onClick = onReload, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Book another appointment")
                }
            }
            options == null -> {
                if (state.busy) Text("Loading appointment options...")
                else Button(onClick = onReload) { Text("Retry") }
            }
            else -> {
                AppointmentCard {
                    Text(options.store, style = type.titleLarge)
                    Text("Store time zone: ${options.timeZone}", color = colors.onSurfaceVariant)
                    BookingMenu(
                        label = "Service",
                        value = options.services.firstOrNull { it.id == state.serviceId }?.name.orEmpty(),
                        items = options.services.map { it.id to it.name },
                        enabled = !state.busy,
                        onSelect = onService
                    )
                    BookingMenu(
                        label = "Date",
                        value = state.date?.let(::formatBookingDate).orEmpty(),
                        items = options.dates.map { it to formatBookingDate(it) },
                        enabled = !state.busy,
                        onSelect = onDate
                    )
                    BookingMenu(
                        label = "Time",
                        value = state.time?.let(::formatBookingTime).orEmpty(),
                        items = options.times.map { it to formatBookingTime(it) },
                        enabled = !state.busy && state.date != null,
                        onSelect = onTime
                    )
                    Button(
                        onClick = onBook,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy && state.serviceId != null &&
                                state.date != null && state.time != null
                    ) {
                        Text(if (state.busy) "Submitting..." else "Confirm booking")
                    }
                }
            }
        }
        if (!state.sessionExpired) {
            BookingNotificationControls(
                receipt = receipt,
                timeZone = options?.timeZone,
                payment = state.payment
            )
        }
    }
}

@Composable
private fun BookingPaymentCard(
    state: BookingState,
    onPay: () -> Unit,
    onRefreshPayment: () -> Unit
) {
    val payment = state.payment
    val type = MaterialTheme.typography
    val status = when (payment?.status) {
        "paid" -> AppointmentStatus.Paid
        "processing" -> AppointmentStatus.Processing
        "canceled" -> AppointmentStatus.Canceled
        null -> if (state.busy) AppointmentStatus.Checking else AppointmentStatus.Unpaid
        else -> AppointmentStatus.Unpaid
    }

    AppointmentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Payment", modifier = Modifier.weight(1f), style = type.titleLarge)
            AppointmentStatusBadge(status)
        }

        when (status) {
            AppointmentStatus.Paid -> {
                val minor = payment?.amountMinor
                val currency = payment?.currency
                if (minor != null && currency != null) {
                    Text("Amount paid", style = type.labelMedium)
                    val amount = BigDecimal.valueOf(minor, 2).toPlainString()
                    Text("${currency.uppercase(Locale.ROOT)} $amount", style = type.headlineSmall)
                }
                if (payment?.sheetSynced == false) {
                    Text("Google Sheets update pending. Tap Refresh payment.", style = type.bodyMedium)
                }
            }
            AppointmentStatus.Unpaid -> {
                Text("Amount due", style = type.labelMedium)
                Text("USD 10.00", style = type.headlineSmall)
                Button(onClick = onPay, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Pay with Stripe")
                }
            }
            AppointmentStatus.Processing -> Text(
                "Your payment is being verified. Refresh in a moment.",
                style = type.bodyMedium
            )
            AppointmentStatus.Canceled -> Text("This appointment was canceled.", style = type.bodyMedium)
            AppointmentStatus.Checking -> Text("Checking payment status...", style = type.bodyMedium)
        }

        OutlinedButton(
            onClick = onRefreshPayment,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Refresh payment")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookingMenu(
    label: String,
    value: String,
    items: List<Pair<String, String>>,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded && enabled) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            items.forEach { (id, title) ->
                DropdownMenuItem(
                    text = { Text(title) },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    }
                )
            }
        }
    }
}
