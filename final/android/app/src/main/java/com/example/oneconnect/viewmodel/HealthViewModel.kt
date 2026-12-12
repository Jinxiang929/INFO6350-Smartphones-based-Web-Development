package com.example.oneconnect.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.oneconnect.model.HealthResponse
import com.example.oneconnect.network.ConnectionMonitor
import com.example.oneconnect.repository.HealthRepository
import com.google.gson.JsonParseException
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

sealed interface HealthUiState {
    data object Loading : HealthUiState
    data object Offline : HealthUiState
    data class Success(val health: HealthResponse) : HealthUiState
    data class Error(val message: String) : HealthUiState
}

class HealthViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = HealthRepository()
    private val connectionMonitor = ConnectionMonitor(application)
    private val retryCount = MutableStateFlow(0L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState = combine(connectionMonitor.isOnline, retryCount) { isOnline, _ ->
        isOnline
    }.flatMapLatest { isOnline ->
        observeBackend(isOnline)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(replayExpirationMillis = 0),
        initialValue = HealthUiState.Loading
    )

    fun checkHealth() {
        retryCount.update { it + 1 }
    }

    private fun observeBackend(isOnline: Boolean): Flow<HealthUiState> = flow {
        if (!isOnline) {
            emit(HealthUiState.Offline)
            return@flow
        }

        emit(HealthUiState.Loading)
        while (true) {
            emit(readBackend())
            delay(5_000)
        }
    }

    private suspend fun readBackend(): HealthUiState = try {
        val health = withTimeoutOrNull(3_000) { repository.getHealth() }

        when {
            health == null -> HealthUiState.Error("Flask did not respond in time.")
            health.status != "ok" -> HealthUiState.Error("Flask reported an unhealthy status.")
            else -> HealthUiState.Success(health)
        }
    } catch (error: HttpException) {
        HealthUiState.Error("Flask returned HTTP ${error.code()}.")
    } catch (_: IOException) {
        HealthUiState.Error("Could not connect to Flask. Check the server and port forwarding.")
    } catch (_: JsonParseException) {
        HealthUiState.Error("Flask returned invalid JSON.")
    }
}