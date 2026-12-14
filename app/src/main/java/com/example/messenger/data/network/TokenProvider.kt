package com.example.messenger.data.network

import java.util.concurrent.atomic.AtomicReference

fun interface TokenProvider {
    fun token(): String?
}

class MemoryTokenProvider(
    initialToken: String? = null
) : TokenProvider {

    private val currentToken =
        AtomicReference<String?>(initialToken)

    override fun token(): String? {
        return currentToken.get()
    }

    fun update(token: String?) {
        currentToken.set(token)
    }
}