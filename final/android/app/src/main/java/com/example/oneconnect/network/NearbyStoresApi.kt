package com.example.oneconnect.network

import com.example.oneconnect.model.NearbyStore
import com.example.oneconnect.model.NearbyStoreRequest
import com.example.oneconnect.model.NearbyStoresResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface NearbyStoresApi {
    @GET("api/stores")
    suspend fun directory(@Header("Authorization") authorization: String): List<NearbyStore>

    @POST("api/stores/nearby")
    suspend fun nearby(
        @Header("Authorization") authorization: String,
        @Body request: NearbyStoreRequest
    ): NearbyStoresResponse
}
