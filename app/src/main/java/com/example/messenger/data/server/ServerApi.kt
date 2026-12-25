package com.example.messenger.data.server

import com.example.messenger.server.api.ServerDetailsDto
import com.example.messenger.server.api.ServerPageDto
import com.example.messenger.server.api.ServerPatch
import com.example.messenger.server.api.ServerSummaryDto
import com.example.messenger.ui.server.ChannelType
import com.example.messenger.ui.server.ServerChannel
import com.example.messenger.ui.server.ServerInfo
import com.example.messenger.ui.server.ServerMember
import com.example.messenger.ui.server.ServerRole

internal class ServerApi(private val remote: RemoteServerDataSource) {
    suspend fun send(changes: Map<Int, ServerPatch>) =
        remote.send(changes).map { require(it.accepted == changes.size) }

    suspend fun search(query: String, sortByName: Boolean, cursor: String?): ServerResult<ServerPage> =
        remote.search(query, sortByName, cursor).map { dto -> dto.toDomain(cursor) }

    suspend fun details(id: Int): ServerResult<ServerInfo> =
        remote.details(id).map { dto -> dto.toDomain(id) }

    private inline fun <T, R> ServerResult<T>.map(transform: (T) -> R): ServerResult<R> =
        when (this) {
            is ServerResult.Success -> try {
                ServerResult.Success(transform(value))
            } catch (_: IllegalArgumentException) {
                ServerResult.Failure(ServerFailure.InvalidData)
            }
            is ServerResult.Failure -> this
        }
}

internal data class ServerPage(val items: List<ServerInfo>, val nextCursor: String?)

private fun ServerPageDto.toDomain(requestCursor: String?): ServerPage {
    val cursor = nextCursor
    require(cursor == null || (cursor.isNotBlank() && cursor != requestCursor && items.isNotEmpty()))
    return ServerPage(items.map { it.toDomain() }.distinctBy { it.id }, cursor)
}

private fun ServerSummaryDto.toDomain(): ServerInfo {
    require(id > 0 && name.isNotBlank() && memberCount >= 0)
    return ServerInfo(id, name, avatarUri, emptyList(), emptyList(), catalogMemberCount = memberCount)
}

private fun ServerDetailsDto.toDomain(requestedId: Int): ServerInfo {
    require(server.id == requestedId)
    return server.toDomain().copy(
        channels = channels.map { channel ->
            require(channel.id > 0 && channel.name.isNotBlank() && channel.category.isNotBlank())
            ServerChannel(channel.id, channel.name, enumValueOf<ChannelType>(channel.type), channel.category)
        },
        members = members.map { member ->
            require(member.id > 0 && member.name.isNotBlank())
            ServerMember(member.id, member.name, enumValueOf<ServerRole>(member.role))
        },
        catalogMemberCount = null
    )
}
