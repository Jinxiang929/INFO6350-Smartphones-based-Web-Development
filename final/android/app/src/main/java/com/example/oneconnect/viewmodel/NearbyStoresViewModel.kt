package com.example.oneconnect.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.location.DeviceLocationException
import com.example.oneconnect.location.watchDeviceLocation
import com.example.oneconnect.model.NearbyStore
import com.example.oneconnect.repository.NearbyStoresRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class NearbyStoresState(
    val directory: List<NearbyStore> = emptyList(),
    val directoryLoading: Boolean = false,
    val directoryError: String? = null,
    val waiting: Boolean = false,
    val radiusKm: Int? = null,
    val stores: List<NearbyStore> = emptyList(),
    val error: String? = null,
    val sessionExpired: Boolean = false
)

class NearbyStoresViewModel : ViewModel() {
    private val repository = NearbyStoresRepository()
    private val state = MutableStateFlow(NearbyStoresState())
    val uiState = state.asStateFlow()
    private var tracking: Job? = null

    private var directoryJob: Job? = null

    fun loadDirectory(token: String) {
        val current = state.value
        if (current.directoryLoading || current.directory.isNotEmpty() || current.sessionExpired) return

        state.value = current.copy(directoryLoading = true, directoryError = null)
        directoryJob = viewModelScope.launch {
            try {
                val directory = repository.directory(token)
                state.value = state.value.copy(directory = directory)
            } catch (error: HttpException) {
                if (error.code() == 401) {
                    state.value = state.value.copy(sessionExpired = true)
                    stop()
                } else {
                    state.value = state.value.copy(directoryError = "Could not load stores.")
                }
            } catch (_: IOException) {
                state.value = state.value.copy(directoryError = "Could not reach OneConnect.")
            } catch (_: JsonParseException) {
                state.value = state.value.copy(directoryError = "Invalid store directory response.")
            } finally {
                state.value = state.value.copy(directoryLoading = false)
            }
        }
    }

    fun close() {
        stop()
        directoryJob?.cancel()
        directoryJob = null
        state.value = NearbyStoresState()
    }

    fun start(context: Context, token: String) {
        if (state.value.sessionExpired) return
        stop()
        state.value = state.value.copy(waiting = true, error = null)

        tracking = viewModelScope.launch {
            try {
                watchDeviceLocation(context.applicationContext).collect { location ->
                    updateStores(token, location.latitude, location.longitude)
                }
            } catch (error: DeviceLocationException) {
                state.value = state.value.copy(waiting = false, error = error.message)
            }
        }
    }

    fun stop() {
        tracking?.cancel()
        tracking = null
    }

    private suspend fun updateStores(token: String, latitude: Double, longitude: Double) {
        try {
            val result = repository.nearby(token, latitude, longitude)
            state.value = state.value.copy(
                waiting = false, radiusKm = result.radiusKm, stores = result.stores, error = null
            )
        } catch (error: HttpException) {
            val expired = error.code() == 401
            state.value = state.value.copy(
                waiting = false,
                sessionExpired = expired,
                error = if (expired) "Your session expired. Sign in again."
                else "Could not load nearby stores. Tap Retry location."
            )
            if (expired) stop()
        } catch (_: IOException) {
            state.value = state.value.copy(waiting = false, error = "Could not reach OneConnect.")
        } catch (_: JsonParseException) {
            state.value = state.value.copy(waiting = false, error = "Invalid nearby stores response.")
        }
    }
}
