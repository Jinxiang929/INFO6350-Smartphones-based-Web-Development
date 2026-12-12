package com.example.oneconnect.ui

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.oneconnect.location.hasNearbyLocationPermission
import com.example.oneconnect.model.NearbyStore
import com.example.oneconnect.viewmodel.NearbyStoresState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyStoresScreen(
    state: NearbyStoresState,
    onStart: (Context) -> Unit,
    onStop: () -> Unit,
    onSelectStore: (NearbyStore) -> Unit,
    onRetryDirectory: () -> Unit,
    onOpenAppointments: () -> Unit,
    onSignInAgain: () -> Unit
) {
    val context = LocalContext.current
    var permissionGranted by remember { mutableStateOf(hasNearbyLocationPermission(context)) }
    var restart by remember { mutableIntStateOf(0) }
    val permissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        restart += 1
    }

    LifecycleStartEffect(restart) {
        permissionGranted = hasNearbyLocationPermission(context)
        if (permissionGranted) onStart(context.applicationContext)
        onStopOrDispose { onStop() }
    }

    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Choose a store", style = type.headlineMedium)

        if (state.sessionExpired) {
            Text("Your session expired. Sign in again.")
            Button(onClick = onSignInAgain) { Text("Sign in again") }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onOpenAppointments) {
                    Icon(
                        AppIcons.Calendar,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("My Appointments", modifier = Modifier.padding(start = 8.dp))
                }
                if (permissionGranted && !state.waiting && state.error == null && state.radiusKm != null) {
                    StatusPill("Location enabled", active = true)
                }
            }
            if (!permissionGranted) {
                Text("Allow location to sort stores by distance.", color = colors.onSurfaceVariant)
                OutlinedButton(onClick = {
                    permissionRequest.launch(arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ))
                }) { Text("Allow location") }
            } else {
                state.error?.let { Text(it, color = colors.error) }
                if (state.waiting && state.stores.isEmpty()) {
                    Text("Finding your location...", color = colors.onSurfaceVariant)
                }
                if (state.error != null || state.waiting) {
                    OutlinedButton(onClick = { restart += 1 }) { Text("Retry location") }
                }
            }

            val nearby = if (permissionGranted && state.error == null) state.stores else emptyList()
            val stores = nearby.ifEmpty { state.directory }
            if (stores.isEmpty() && state.directoryLoading) Text("Loading stores...")
            if (stores.isEmpty()) {
                state.directoryError?.let {
                    Text(it, color = colors.error)
                    OutlinedButton(onClick = onRetryDirectory) { Text("Retry stores") }
                }
            } else {
                Text(
                    if (nearby.isEmpty()) "All demo stores" else "Nearby stores",
                    style = type.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
                stores.forEach { store ->
                    StoreCard(store = store, onClick = { onSelectStore(store) })
                }
            }
        }
    }
}

@Composable
private fun StoreCard(store: NearbyStore, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(store.name, style = type.titleMedium)
                    Text(store.city, style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
                store.distanceKm?.let { distance ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer
                    ) {
                        Text(
                            String.format(Locale.US, "%.2f km", distance),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            style = type.labelMedium
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Book appointment", color = colors.primary, style = type.labelLarge)
                Icon(
                    AppIcons.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.primary
                )
            }
        }
    }
}
