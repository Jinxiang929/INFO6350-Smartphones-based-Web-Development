package com.example.oneconnect.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.oneconnect.MainActivity
import com.example.oneconnect.R
import com.example.oneconnect.model.BookingPayment
import com.example.oneconnect.model.BookingReceipt
import java.math.BigDecimal
import java.util.Locale

internal class BookingNotifications(context: Context) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)
    private val posted = appContext.getSharedPreferences("booking_notifications", Context.MODE_PRIVATE)

    fun hasRuntimePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    appContext, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

    fun canPost(): Boolean =
        hasRuntimePermission() && manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    fun postConfirmation(booking: BookingReceipt, timeZone: String?) {
        if (booking.status != "confirmed") return
        val appointment = "${booking.date} at ${booking.time}"
        val timeLabel = if (timeZone.isNullOrBlank()) appointment else "$appointment ($timeZone)"
        postOnce(
            tag = "booking:${booking.bookingId}:${booking.date}:${booking.time}",
            title = "Booking #${booking.bookingId} confirmed",
            text = "${booking.service} · $appointment",
            expanded = "${booking.service}\n$timeLabel"
        )
    }

    fun postPaymentConfirmation(booking: BookingReceipt, payment: BookingPayment) {
        if (payment.status != "paid") return
        val amountMinor = payment.amountMinor ?: return
        val currency = payment.currency?.uppercase(Locale.ROOT) ?: return
        val amount = BigDecimal.valueOf(amountMinor, 2).toPlainString()
        val text = "Amount paid: $currency $amount"

        postOnce(
            tag = "payment:${booking.bookingId}:${booking.date}:${booking.time}",
            title = "Booking #${booking.bookingId} payment received",
            text = text,
            expanded = text
        )
    }

    @SuppressLint("MissingPermission")
    private fun postOnce(tag: String, title: String, text: String, expanded: String) {
        if (!canPost() || posted.getBoolean(tag, false)) return

        val channel = NotificationChannel(
            CHANNEL_ID, "Booking updates", NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Appointment and payment confirmations"
        }
        manager.createNotificationChannel(channel)

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openApp = PendingIntent.getActivity(
            appContext, 0, launchIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_booking_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        try {
            manager.notify(tag, 1, notification)
        } catch (_: SecurityException) {
            return
        }
        posted.edit().putBoolean(tag, true).apply()
    }

    private companion object {
        const val CHANNEL_ID = "booking_confirmations"
    }
}
