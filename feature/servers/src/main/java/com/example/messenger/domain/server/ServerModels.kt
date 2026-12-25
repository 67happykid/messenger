package com.example.messenger.domain.server

import kotlinx.serialization.Serializable

enum class ServerRole {
    OWNER,
    ADMIN,
    MEMBER
}

enum class ChannelType {
    TEXT,
    VOICE
}

data class ServerMember(
    val id: Int,
    val name: String,
    val role: ServerRole
)

@Serializable
data class ServerChannel(
    val id: Int,
    val name: String,
    val type: ChannelType,
    val category: String
)

data class ServerInfo(
    val id: Int,
    val name: String,
    val avatarUri: String? = null,
    val channels: List<ServerChannel>,
    val members: List<ServerMember>,
    val catalogMemberCount: Int? = null
) {
    val memberCount: Int
        get() = catalogMemberCount ?: members.size
}

internal data class ServerCatalog(val servers: List<ServerInfo>, val updatedAt: Long) {
    fun isStale(now: Long) = updatedAt <= 0 || now < updatedAt || now - updatedAt >= 300_000L

    fun search(query: String, byName: Boolean): List<ServerInfo> {
        val matches = servers.filter { it.name.contains(query.trim(), ignoreCase = true) }
        return if (byName) matches.sortedBy { it.name.lowercase() } else matches
    }
}

const val ME = 1

fun ServerInfo.myRole(): ServerRole? = members.firstOrNull { it.id == ME }?.role

fun ServerRole?.canManage(): Boolean = this == ServerRole.OWNER || this == ServerRole.ADMIN
