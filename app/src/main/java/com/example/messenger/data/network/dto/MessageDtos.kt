package com.example.messenger.data.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MessageDto(
    val id: String,
    val sequence: Long,
    val text: String,
    val timestamp: Long,
    @SerialName("is_from_me") val isFromMe: Boolean
)

@Serializable
data class MessagePageDto(
    val items: List<MessageDto>,
    @SerialName("next_cursor") val nextCursor: Long? = null,
    val generation: String? = null
)

@Serializable
data class SendMessageDto(
    @SerialName("client_id") val clientId: String,
    val text: String
)