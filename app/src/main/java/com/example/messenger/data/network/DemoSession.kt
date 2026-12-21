package com.example.messenger.data.network

import com.example.messenger.di.NetworkModule
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DemoSession @Inject constructor(
    private val tokens: MemoryTokenProvider
) {
    fun reauthorize() {
        tokens.update(NetworkModule.DEMO_TOKEN)
    }
}