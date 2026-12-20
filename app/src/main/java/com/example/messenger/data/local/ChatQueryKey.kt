package com.example.messenger.data.local

import com.example.messenger.domain.ChatSearchParams
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

fun ChatSearchParams.toCacheKey(): String {
    val normalizedQuery = query
        .trim()
        .lowercase(Locale.ROOT)

    val favorites = favoriteIds?.let { ids ->
        JsonArray(
            ids.sorted().map { id ->
                JsonPrimitive(id)
            }
        )
    } ?: JsonNull

    return buildJsonObject {
        put("query", normalizedQuery)
        put("favoriteIds", favorites)
    }.toString()
}