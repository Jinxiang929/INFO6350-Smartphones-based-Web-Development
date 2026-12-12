package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

data class NearbyStoreRequest(val latitude: Double, val longitude: Double)

data class NearbyStore(
    val id: String,
    val name: String,
    val city: String,
    @SerializedName("distance_km") val distanceKm: Double? = null
)

data class NearbyStoresResponse(
    @SerializedName("radius_km") val radiusKm: Int,
    val stores: List<NearbyStore>
)
