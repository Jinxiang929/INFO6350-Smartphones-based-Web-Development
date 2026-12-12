package com.example.oneconnect.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

class DeviceLocationException(message: String) : Exception(message)

private fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun hasNearbyLocationPermission(context: Context): Boolean =
    context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

@SuppressLint("MissingPermission")
fun watchDeviceLocation(context: Context): Flow<Location> = callbackFlow {
    if (!hasNearbyLocationPermission(context)) {
        close(DeviceLocationException("Allow location access and try again."))
        return@callbackFlow
    }

    val manager = context.getSystemService(LocationManager::class.java)
    if (manager == null || !LocationManagerCompat.isLocationEnabled(manager)) {
        close(DeviceLocationException("Turn on device location, then tap Retry location."))
        return@callbackFlow
    }

    val precise = context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    val providers = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        if (precise) add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }
    val provider = providers.firstOrNull { manager.isProviderEnabled(it) }
    if (provider == null) {
        close(DeviceLocationException("No location provider is available."))
        return@callbackFlow
    }

    val quality = if (precise) LocationRequestCompat.QUALITY_HIGH_ACCURACY
    else LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY
    val request = LocationRequestCompat.Builder(5_000L)
        .setQuality(quality)
        .setMinUpdateIntervalMillis(5_000L)
        .setMinUpdateDistanceMeters(25f)
        .build()

    val listener = object : LocationListenerCompat {
        override fun onLocationChanged(location: Location) {
            trySend(location)
        }

        override fun onProviderDisabled(provider: String) {
            close(DeviceLocationException("Location turned off. Turn it on and retry."))
        }
    }

    try {
        val recent = manager.getLastKnownLocation(provider)
        val now = SystemClock.elapsedRealtimeNanos()
        if (recent != null && now - recent.elapsedRealtimeNanos in 0L..30_000_000_000L) {
            trySend(recent)
        }
        LocationManagerCompat.requestLocationUpdates(
            manager, provider, request, ContextCompat.getMainExecutor(context), listener
        )
    } catch (_: SecurityException) {
        close(DeviceLocationException("Allow location access and try again."))
        return@callbackFlow
    } catch (_: IllegalArgumentException) {
        close(DeviceLocationException("Location provider unavailable. Tap Retry location."))
        return@callbackFlow
    }

    awaitClose { LocationManagerCompat.removeUpdates(manager, listener) }
}.conflate()
