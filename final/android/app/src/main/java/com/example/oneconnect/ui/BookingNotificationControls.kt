package com.example.oneconnect.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.oneconnect.model.BookingPayment
import com.example.oneconnect.model.BookingReceipt
import com.example.oneconnect.notification.BookingNotifications

@Composable
internal fun BookingNotificationControls(
    receipt: BookingReceipt?,
    timeZone: String?,
    payment: BookingPayment?
) {
    val context = LocalContext.current
    val notifier = remember(context.applicationContext) {
        BookingNotifications(context.applicationContext)
    }
    var allowed by remember(notifier) { mutableStateOf(notifier.canPost()) }
    var prompted by rememberSaveable { mutableStateOf(false) }
    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        allowed = notifier.canPost()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = notifier.canPost()
    }

    LaunchedEffect(receipt, timeZone, allowed) {
        if (allowed && receipt != null) notifier.postConfirmation(receipt, timeZone)
    }

    LaunchedEffect(receipt, payment, allowed) {
        if (allowed && receipt != null && payment != null) {
            notifier.postPaymentConfirmation(receipt, payment)
        }
    }

    if (!allowed) {
        val canRequest = !prompted && !notifier.hasRuntimePermission()
        OutlinedButton(onClick = {
            if (canRequest) {
                prompted = true
                requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                val settings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                context.startActivity(settings)
            }
        }) {
            Text(if (canRequest) "Enable booking notifications" else "Notification settings")
        }
    }
}
