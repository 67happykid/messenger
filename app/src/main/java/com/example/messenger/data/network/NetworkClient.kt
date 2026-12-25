package com.example.messenger.data.network

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object NetworkClient {

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = false
    }

    fun createChatApi(
        baseUrl: String,
        tokenProvider: TokenProvider,
        enableLogging: Boolean = false
    ): ChatApi {
        val apiUrl = baseUrl.toHttpUrl()

        val logging = HttpLoggingInterceptor().apply {
            level = if (enableLogging) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }

            redactHeader("Authorization")
            redactHeader("Cookie")
        }

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val requestUrl = originalRequest.url

                val isApiOrigin =
                    requestUrl.scheme == apiUrl.scheme &&
                            requestUrl.host == apiUrl.host &&
                            requestUrl.port == apiUrl.port

                val token = tokenProvider.token()

                val request = originalRequest.newBuilder()
                    .header("Accept", "application/json")
                    .apply {
                        if (isApiOrigin && (requestUrl.host == "127.0.0.1" || requestUrl.host == "localhost")) {
                            header("Connection", "close")
                        }
                        if (isApiOrigin && !token.isNullOrBlank()) {
                            header(
                                "Authorization",
                                "Bearer $token"
                            )
                        } else {
                            removeHeader("Authorization")
                        }
                    }
                    .build()

                chain.proceed(request)
            }
            .addInterceptor(logging)
            .build()

        return Retrofit.Builder()
            .baseUrl(apiUrl)
            .client(httpClient)
            .addConverterFactory(
                json.asConverterFactory(
                    "application/json".toMediaType()
                )
            )
            .build()
            .create(ChatApi::class.java)
    }
}