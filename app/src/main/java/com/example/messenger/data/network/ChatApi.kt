package com.example.messenger.data.network

import com.example.messenger.data.network.dto.ChatPageDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface ChatApi {

    @GET("chats")
    suspend fun searchChats(
        @Query("q")
        query: String = "",

        @Query("favorite_ids")
        favoriteIds: String? = null,

        @Query("cursor")
        cursor: String? = null,

        @Query("limit")
        limit: Int = 20
    ): Response<ChatPageDto>
}