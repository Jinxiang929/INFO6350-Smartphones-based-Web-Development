package com.example.oneconnect.repository

import com.example.oneconnect.model.HealthResponse
import com.example.oneconnect.network.HealthApi

class HealthRepository(private val api: HealthApi = HealthApi.create()) {
    suspend fun getHealth(): HealthResponse = api.getHealth()
}