package com.example.messenger.backend

import com.example.messenger.server.api.ServerChannelDto
import com.example.messenger.server.api.ServerDetailsDto
import com.example.messenger.server.api.ServerMemberDto
import com.example.messenger.server.api.ServerSummaryDto

internal fun demoServers(): List<ServerDetailsDto> = (1..15).map { id ->
    val displayNumber = if (id == 15) 67 else id
    val members = createSampleMembers(id)
    ServerDetailsDto(
        server = ServerSummaryDto(id, "Server Community $displayNumber", memberCount = members.size),
        channels = createSampleChannels(id),
        members = members
    )
}

private fun createSampleMembers(serverId: Int): List<ServerMemberDto> {
    return (1..serverId * 14).map { memberId ->
        val role = when {
            memberId == 1 && serverId == 1 -> "OWNER"
            memberId == 1 && serverId == 2 -> "ADMIN"
            memberId == 1 -> "MEMBER"
            memberId == 2 -> "OWNER"
            else -> "MEMBER"
        }

        ServerMemberDto(
            id = memberId,
            name = if (memberId == 1) "Вы" else "Member $memberId · S$serverId",
            role = role
        )
    }
}

private fun createSampleChannels(serverId: Int): List<ServerChannelDto> {
    val names = listOf(
        "announcements",
        "rules",
        "general",
        "introductions",
        "memes",
        "projects-$serverId",
        "General voice",
        "Gaming room"
    )

    return names.mapIndexed { index, name ->
        val type = if (index >= 6) "VOICE" else "TEXT"
        val category = when {
            index < 2 -> "ИНФОРМАЦИЯ"
            type == "TEXT" -> "ТЕКСТОВЫЕ КАНАЛЫ"
            else -> "ГОЛОСОВЫЕ КАНАЛЫ"
        }

        ServerChannelDto(
            id = serverId * 100 + index,
            name = name,
            type = type,
            category = category
        )
    }
}
