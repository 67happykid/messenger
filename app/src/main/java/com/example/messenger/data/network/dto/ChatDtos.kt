package com.example.messenger.data.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    val id: Int,
    @SerialName("display_name")
    val displayName: String
)

@Serializable
data class ChatDto(
    val id: Int,
    val title: String,
    @SerialName("last_message")
    val lastMessage: String,
    val peer: UserDto?
)

@Serializable
data class ChatPageDto(
    val items: List<ChatDto>,
    @SerialName("next_cursor")
    val nextCursor: String?
)

@Serializable
data class ApiErrorDto(
    val code: String? = null
)