package com.example.messenger.domain

class ChatCachePolicy(
    private val ttlMillis: Long = 5 * 60 * 1000L
) {

    init {
        require(ttlMillis > 0)
    }

    fun isStale(
        snapshot: ChatSnapshot,
        nowMillis: Long
    ): Boolean {
        if (snapshot.isLocalSearch) {
            return true
        }

        val refreshedAt = snapshot.lastRefreshAtMillis

        if (refreshedAt <= 0 || nowMillis < refreshedAt) {
            return true
        }

        return nowMillis - refreshedAt >= ttlMillis
    }
}