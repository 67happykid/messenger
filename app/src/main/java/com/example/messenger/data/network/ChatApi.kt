package com.example.messenger.data.network

import com.example.messenger.data.network.dto.ChatPageDto
import com.example.messenger.data.network.dto.MessageDto
import com.example.messenger.data.network.dto.MessagePageDto
import com.example.messenger.data.network.dto.SendMessageDto
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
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

    @GET("chats/{chatId}/messages")
    suspend fun getMessages(
        @Path("chatId") chatId: Int,
        @Query("before") before: Long?,
        @Query("after") after: Long?,
        @Query("q") query: String?,
        @Query("limit") limit: Int,
        @Query("generation") generation: String? = null
    ): Response<MessagePageDto>

    @POST("chats/{chatId}/messages")
    suspend fun sendMessage(
        @Path("chatId") chatId: Int,
        @Body message: SendMessageDto
    ): Response<MessageDto>
}