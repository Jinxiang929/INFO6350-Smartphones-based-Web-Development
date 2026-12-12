package com.example.oneconnect.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

internal object RetrofitClient {
    private val client = OkHttpClient.Builder()
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    val instance: Retrofit = Retrofit.Builder()
        .baseUrl("http://127.0.0.1:5002/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val speechInstance: Retrofit by lazy {
        instance.newBuilder()
            .client(
                client.newBuilder()
                    .readTimeout(60, TimeUnit.SECONDS)
                    .callTimeout(60, TimeUnit.SECONDS)
                    .build()
            )
            .build()
    }
}