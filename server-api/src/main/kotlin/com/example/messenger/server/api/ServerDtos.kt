package com.example.messenger.server.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ServerSummaryDto(
    val id: Int,
    val name: String,
    @SerialName("avatar_uri") val avatarUri: String? = null,
    @SerialName("member_count") val memberCount: Int
)

@Serializable
data class ServerPageDto(
    val items: List<ServerSummaryDto>,
    @SerialName("next_cursor") val nextCursor: String? = null
)

@Serializable
data class ServerDetailsDto(
    val server: ServerSummaryDto,
    val channels: List<ServerChannelDto>,
    val members: List<ServerMemberDto>
)

@Serializable
data class ServerChannelDto(val id: Int, val name: String, val type: String, val category: String)

@Serializable
data class ServerMemberDto(val id: Int, val name: String, val role: String)

@Serializable
data class ServerErrorDto(val code: String? = null)

const val DEMO_SERVER_TOKEN = "messenger-local-demo"

@Serializable
data class ServerPatch(
    val hidden: Boolean = false,
    val name: String? = null,
    val channels: Map<Int, ServerChannelDto?> = emptyMap(),
    val roles: Map<Int, String?> = emptyMap()
)

@Serializable
data class SyncReceipt(val accepted: Int)
