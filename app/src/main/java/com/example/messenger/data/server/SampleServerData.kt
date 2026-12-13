package com.example.messenger.data.server

import com.example.messenger.ui.server.ChannelType
import com.example.messenger.ui.server.ME
import com.example.messenger.ui.server.ServerChannel
import com.example.messenger.ui.server.ServerMember
import com.example.messenger.ui.server.ServerRole

internal data class SampleServer(
    val id: Int,
    val name: String,
    val avatarUri: String? = null
)

internal data class SampleServerDetails(
    val channels: List<ServerChannel>,
    val members: List<ServerMember>
)

internal fun loadSampleServerCatalog(): List<SampleServer> = listOf(
    SampleServer(id = 1, name = "Server Community 1"),
    SampleServer(id = 2, name = "Server Community 2"),
    SampleServer(id = 3, name = "Server Community 3"),
    SampleServer(id = 4, name = "Server Community 4"),
    SampleServer(id = 5, name = "Server Community 5"),
    SampleServer(id = 6, name = "Server Community 6"),
    SampleServer(id = 7, name = "Server Community 7"),
    SampleServer(id = 8, name = "Server Community 8"),
    SampleServer(id = 9, name = "Server Community 9"),
    SampleServer(id = 10, name = "Server Community 10"),
    SampleServer(id = 11, name = "Server Community 11"),
    SampleServer(id = 12, name = "Server Community 12"),
    SampleServer(id = 13, name = "Server Community 13"),
    SampleServer(id = 14, name = "Server Community 14"),
    SampleServer(id = 15, name = "Server Community 67"),
)

internal fun loadSampleServerDetails(): Map<Int, SampleServerDetails> =
    (1..15).associateWith { serverId ->
        SampleServerDetails(
            channels = createSampleChannels(serverId),
            members = createSampleMembers(serverId)
        )
    }

private fun createSampleMembers(serverId: Int): List<ServerMember> {
    return (1..serverId * 14).map { memberId ->
        val role = when {
            memberId == ME && serverId == 1 -> ServerRole.OWNER
            memberId == ME && serverId == 2 -> ServerRole.ADMIN
            memberId == ME -> ServerRole.MEMBER
            memberId == 2 -> ServerRole.OWNER
            else -> ServerRole.MEMBER
        }

        ServerMember(
            id = memberId,
            name = if (memberId == ME) "Вы" else "Member $memberId · S$serverId",
            role = role
        )
    }
}

private fun createSampleChannels(serverId: Int): List<ServerChannel> {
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
        val type = if (index >= 6) ChannelType.VOICE else ChannelType.TEXT
        val category = when {
            index < 2 -> "ИНФОРМАЦИЯ"
            type == ChannelType.TEXT -> "ТЕКСТОВЫЕ КАНАЛЫ"
            else -> "ГОЛОСОВЫЕ КАНАЛЫ"
        }

        ServerChannel(
            id = serverId * 100 + index,
            name = name,
            type = type,
            category = category
        )
    }
}
