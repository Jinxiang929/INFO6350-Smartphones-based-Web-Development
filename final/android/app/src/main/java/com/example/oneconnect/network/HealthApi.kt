package com.example.oneconnect.network

import com.example.oneconnect.model.HealthResponse
import retrofit2.http.GET

interface HealthApi {
    @GET("api/health")
    suspend fun getHealth(): HealthResponse

    companion object {
        fun create(): HealthApi = RetrofitClient.instance.create(HealthApi::class.java)
    }
}