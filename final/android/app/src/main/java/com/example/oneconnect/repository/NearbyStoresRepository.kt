package com.example.oneconnect.repository

import com.example.oneconnect.model.NearbyStoreRequest
import com.example.oneconnect.network.NearbyStoresApi
import com.example.oneconnect.network.RetrofitClient

class NearbyStoresRepository {
    private val api = RetrofitClient.instance.create(NearbyStoresApi::class.java)

    suspend fun directory(token: String) = api.directory("Bearer $token")

    suspend fun nearby(token: String, latitude: Double, longitude: Double) =
        api.nearby("Bearer $token", NearbyStoreRequest(latitude, longitude))
}
