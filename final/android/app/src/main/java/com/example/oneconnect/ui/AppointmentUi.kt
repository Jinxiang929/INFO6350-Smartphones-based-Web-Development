package com.example.oneconnect.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

internal enum class AppointmentStatus(val label: String) {
    Paid("Paid"),
    Unpaid("Unpaid"),
    Processing("Processing"),
    Canceled("Canceled"),
    Checking("Checking...")
}

@Composable
internal fun AppointmentStatusBadge(status: AppointmentStatus) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val (background, foreground) = when (status) {
        AppointmentStatus.Paid -> colors.tertiaryContainer to colors.onTertiaryContainer
        AppointmentStatus.Unpaid -> if (dark) {
            Color(0xFF503416) to Color(0xFFFFD894)
        } else {
            Color(0xFFFFEECF) to Color(0xFF73430B)
        }
        AppointmentStatus.Processing -> colors.primaryContainer to colors.onPrimaryContainer
        AppointmentStatus.Canceled -> colors.errorContainer to colors.onErrorContainer
        AppointmentStatus.Checking -> colors.surfaceContainerHigh to colors.onSurfaceVariant
    }

    Surface(color = background, contentColor = foreground, shape = CircleShape) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).background(foreground, CircleShape))
            Text(status.label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun AppointmentCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
internal fun AppointmentDetails(
    service: String,
    store: String,
    date: String,
    time: String,
    timeZone: String?
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(service, style = type.titleLarge)
        Text(store, style = type.bodyMedium, color = colors.onSurfaceVariant)
    }
    Row(
        modifier = Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            AppIcons.Calendar,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${formatBookingDate(date)} at ${formatBookingTime(time)}",
                style = type.bodyMedium
            )
            if (!timeZone.isNullOrBlank()) {
                Text(timeZone, style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun AppointmentError(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium
    ) {
        Text(message, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun AppointmentQrPanel(
    bookingId: Long,
    image: Bitmap?,
    loading: Boolean,
    error: String?
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when {
            image != null -> {
                Surface(
                    modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth(),
                    color = Color.White,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "QR code for booking $bookingId",
                        modifier = Modifier.padding(16.dp).fillMaxWidth().aspectRatio(1f),
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None
                    )
                }
                Text(
                    "Scan with your phone camera to view appointment details.",
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            loading -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                Text("Loading QR code...", style = MaterialTheme.typography.bodyMedium)
            }
            error != null -> AppointmentError(error)
            else -> Text(
                "The QR code is unavailable. Refresh to try again.",
                color = colors.onSurfaceVariant
            )
        }
    }
}

private val bookingDateFormat = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)
private val bookingTimeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

internal fun formatBookingDate(date: String): String =
    try {
        LocalDate.parse(date).format(bookingDateFormat)
    } catch (_: DateTimeParseException) {
        date
    }

internal fun formatBookingTime(time: String): String =
    try {
        LocalTime.parse(time).format(bookingTimeFormat)
    } catch (_: DateTimeParseException) {
        time
    }
