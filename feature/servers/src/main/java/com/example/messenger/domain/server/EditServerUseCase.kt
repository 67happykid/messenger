package com.example.messenger.domain.server

import javax.inject.Inject

internal sealed interface EditResult {
    data object Saved : EditResult
    data object Unchanged : EditResult
    data object Denied : EditResult
    data object OwnerRequired : EditResult
    data object OwnerCannotLeave : EditResult
    data class Failed(val error: ServerFailure) : EditResult
}

internal class EditServerUseCase @Inject constructor(private val repository: ServerRepository) {
    suspend operator fun invoke(servers: List<ServerInfo>, edit: ServerEdit): EditResult {
        val server = servers.firstOrNull { it.id == edit.serverId } ?: return EditResult.Unchanged
        val role = server.myRole() ?: return EditResult.Denied
        if (edit !is ServerEdit.LeaveServer && edit !is ServerEdit.DeleteServer && !role.canManage()) {
            return EditResult.Denied
        }

        val updated = when (edit) {
            is ServerEdit.DeleteServer -> {
                if (role != ServerRole.OWNER) return EditResult.OwnerRequired
                null
            }
            is ServerEdit.LeaveServer -> {
                if (role == ServerRole.OWNER) return EditResult.OwnerCannotLeave
                null
            }
            is ServerEdit.RenameServer -> server.copy(name = edit.name.normalized() ?: return EditResult.Unchanged)
            is ServerEdit.SetAvatar -> server.copy(avatarUri = edit.uri)
            is ServerEdit.CreateChannel -> {
                val id = maxOf(10000, (servers.flatMap { it.channels }.maxOfOrNull { it.id } ?: 0) + 1)
                val name = edit.name.normalized() ?: return EditResult.Unchanged
                server.copy(channels = server.channels + ServerChannel(id, name, edit.type, edit.type.category()))
            }
            is ServerEdit.EditChannel -> {
                val name = edit.name.normalized() ?: return EditResult.Unchanged
                server.copy(channels = server.channels.map {
                    if (it.id == edit.channelId) it.copy(name = name, type = edit.type, category = edit.type.category())
                    else it
                })
            }
            is ServerEdit.DeleteChannel -> server.copy(channels = server.channels.filterNot { it.id == edit.channelId })
            is ServerEdit.ChangeRole -> {
                if (role != ServerRole.OWNER || edit.role == ServerRole.OWNER || edit.memberId == ME) {
                    return EditResult.Denied
                }
                server.copy(members = server.members.map {
                    if (it.id == edit.memberId && it.role != ServerRole.OWNER) it.copy(role = edit.role) else it
                })
            }
            is ServerEdit.KickMember -> server.copy(members = server.members.filterNot {
                it.id == edit.memberId && it.id != ME && it.role != ServerRole.OWNER &&
                    (role == ServerRole.OWNER || it.role == ServerRole.MEMBER)
            })
        }
        if (updated == server) return EditResult.Unchanged
        val error = repository.saveChanges(server, updated)
        return if (error == null) EditResult.Saved else EditResult.Failed(error)
    }

    private fun String.normalized() = trim().take(80).takeIf { it.isNotEmpty() }

    private fun ChannelType.category() = when (this) {
        ChannelType.TEXT -> "ТЕКСТОВЫЕ КАНАЛЫ"
        ChannelType.VOICE -> "ГОЛОСОВЫЕ КАНАЛЫ"
    }
}
