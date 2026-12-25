package com.example.messenger.data.server

import com.example.messenger.server.api.ServerPatch
import com.example.messenger.server.api.ServerChannelDto
import androidx.room.withTransaction
import com.example.messenger.ui.server.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class ServerCatalog(val servers: List<ServerInfo>, val updatedAt: Long) {
    fun isStale(now: Long) = updatedAt <= 0 || now < updatedAt || now - updatedAt >= 300_000L

    fun search(query: String, byName: Boolean): List<ServerInfo> {
        val matches = servers.filter { it.name.contains(query.trim(), ignoreCase = true) }
        return if (byName) matches.sortedBy { it.name.lowercase() } else matches
    }
}

// Сохраняем только изменённые поля. Новые участники и каналы API остаются видны.
@Serializable
private data class LocalChanges(
    val hidden: Boolean = false,
    val name: String? = null,
    val avatar: String? = null,
    val channels: Map<Int, ServerChannel?> = emptyMap(),
    val roles: Map<Int, ServerRole?> = emptyMap()
)

private fun EditEntity?.changes(): LocalChanges =
    this?.let { Json.decodeFromString<LocalChanges>(it.changes) } ?: LocalChanges()

private fun ServerWithDetails.toDomain(): ServerInfo? {
    val local = edit.changes()
    if (local.hidden) return null
    val merged = channels.sortedBy { it.position }.associateTo(linkedMapOf()) {
        it.id to ServerChannel(it.id, it.name, ChannelType.valueOf(it.type), it.category)
    }
    for ((id, value) in local.channels) {
        if (value == null) merged.remove(id) else merged[id] = value
    }
    return ServerInfo(
        server.id, local.name ?: server.name, local.avatar ?: server.avatarUri,
        merged.values.toList(),
        members.sortedBy { it.position }.mapNotNull {
            val role = local.roles.getOrDefault(it.id, ServerRole.valueOf(it.role))
            role?.let { roleValue -> ServerMember(it.id, it.name, roleValue) }
        }
    )
}

internal class LocalServerDataSource(private val db: ServerDatabase) {
    val dao = db.servers()
    val catalog = dao.observe().map { snapshot ->
        snapshot?.let {
            ServerCatalog(it.servers.sortedBy { row -> row.server.position }.mapNotNull { row ->
                row.toDomain()
            }, it.catalog.updatedAt)
        }
    }.flowOn(Dispatchers.Default)

    fun patch(row: EditEntity): ServerPatch {
        val edit = row.changes()
        return ServerPatch(edit.hidden, edit.name, edit.channels.mapValues { (_, channel) ->
            channel?.let { ServerChannelDto(it.id, it.name, it.type.name, it.category) }
        }, edit.roles.mapValues { it.value?.name })
    }

    suspend fun replace(
        servers: List<ServerInfo>, timestamp: Long, sent: List<EditEntity> = emptyList(),
        success: SyncOperation? = null
    ) = db.withTransaction {
        // Подтверждаем только ту версию правок, которую отправили. URI аватара доступен лишь на этом устройстве.
        for (row in sent) {
            if (dao.edit(row.serverId) != row) continue
            val avatar = row.changes().avatar
            if (avatar == null || row.changes().hidden) dao.removeEdit(row.serverId)
            else dao.saveEdit(EditEntity(row.serverId, Json.encodeToString(LocalChanges(avatar = avatar))))
        }
        if (success != null) dao.record(success)
        dao.clearServers()
        dao.insertServers(servers.mapIndexed { position, s ->
            ServerEntity(s.id, s.name, s.avatarUri, position)
        })
        dao.insertChannels(servers.flatMap { s ->
            s.channels.mapIndexed { position, c ->
                ChannelEntity(s.id, c.id, c.name, c.type.name, c.category, position)
            }
        })
        dao.insertMembers(servers.flatMap { s ->
            s.members.mapIndexed { position, m ->
                MemberEntity(s.id, m.id, m.name, m.role.name, position)
            }
        })
        dao.saveCatalog(CatalogEntity(updatedAt = timestamp))
    }

    suspend fun saveChanges(before: ServerInfo, after: ServerInfo?) = db.withTransaction {
        val old = dao.edit(before.id).changes()
        val changes = if (after == null) old.copy(hidden = true) else {
            val channels = old.channels.toMutableMap()
            val updated = after.channels.associateBy { it.id }
            for (channel in before.channels) {
                if (channel.id !in updated) channels[channel.id] = null
            }
            for (channel in after.channels) {
                if (channel !in before.channels) channels[channel.id] = channel
            }
            val roles = old.roles.toMutableMap()
            val members = after.members.associateBy { it.id }
            for (member in before.members) {
                val newRole = members[member.id]?.role
                if (newRole != member.role) roles[member.id] = newRole
            }
            old.copy(
                name = if (before.name != after.name) after.name else old.name,
                avatar = if (before.avatarUri != after.avatarUri) after.avatarUri else old.avatar,
                channels = channels, roles = roles
            )
        }
        dao.saveEdit(EditEntity(before.id, Json.encodeToString(changes), pending = true))
    }
}
