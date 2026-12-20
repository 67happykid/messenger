package com.example.messenger.domain

data class ChatSearchParams(
    val query: String = "",
    val favoriteIds: Set<Int>? = null
)