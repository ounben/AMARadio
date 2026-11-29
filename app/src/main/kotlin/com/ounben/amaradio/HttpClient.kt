package com.ounben.amaradio

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object HttpClient {
    @JvmStatic
    val instance: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
