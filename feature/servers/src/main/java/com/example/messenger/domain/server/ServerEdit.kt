package com.example.messenger.domain.server

sealed interface ServerEdit {
    val serverId: Int

    data class RenameServer(override val serverId: Int, val name: String) : ServerEdit
    data class SetAvatar(override val serverId: Int, val uri: String) : ServerEdit

    data class CreateChannel(
        override val serverId: Int,
        val name: String,
        val type: ChannelType
    ) : ServerEdit

    data class EditChannel(
        override val serverId: Int,
        val channelId: Int,
        val name: String,
        val type: ChannelType
    ) : ServerEdit

    data class DeleteChannel(override val serverId: Int, val channelId: Int) : ServerEdit
    data class ChangeRole(override val serverId: Int, val memberId: Int, val role: ServerRole) : ServerEdit
    data class KickMember(override val serverId: Int, val memberId: Int) : ServerEdit
    data class LeaveServer(override val serverId: Int) : ServerEdit
    data class DeleteServer(override val serverId: Int) : ServerEdit
}
