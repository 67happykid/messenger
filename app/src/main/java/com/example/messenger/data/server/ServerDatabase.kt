package com.example.messenger.data.server

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "catalog")
internal data class CatalogEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long
)

@Entity(tableName = "servers")
internal data class ServerEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val avatarUri: String?,
    val position: Int,
    val catalogId: Int = 1
)

@Entity(
    tableName = "channels", primaryKeys = ["serverId", "id"],
    foreignKeys = [ForeignKey(entity = ServerEntity::class, parentColumns = ["id"],
        childColumns = ["serverId"], onDelete = ForeignKey.CASCADE)]
)
internal data class ChannelEntity(
    val serverId: Int, val id: Int, val name: String, val type: String,
    val category: String, val position: Int
)

@Entity(
    tableName = "members", primaryKeys = ["serverId", "id"],
    foreignKeys = [ForeignKey(entity = ServerEntity::class, parentColumns = ["id"],
        childColumns = ["serverId"], onDelete = ForeignKey.CASCADE)]
)
internal data class MemberEntity(
    val serverId: Int, val id: Int, val name: String, val role: String, val position: Int
)

// Локальные настройки ЛР8 живут независимо от заменяемого снимка API.
@Entity(tableName = "server_edits")
internal data class EditEntity(@PrimaryKey val serverId: Int, val changes: String)

internal data class ServerWithDetails(
    @Embedded val server: ServerEntity,
    @Relation(parentColumn = "id", entityColumn = "serverId") val channels: List<ChannelEntity>,
    @Relation(parentColumn = "id", entityColumn = "serverId") val members: List<MemberEntity>,
    @Relation(parentColumn = "id", entityColumn = "serverId") val edit: EditEntity?
)

internal data class CatalogWithServers(
    @Embedded val catalog: CatalogEntity,
    @Relation(entity = ServerEntity::class, parentColumn = "id", entityColumn = "catalogId")
    val servers: List<ServerWithDetails>
)

@Dao
internal interface ServerDao {
    @Transaction
    @Query("SELECT * FROM catalog WHERE id = 1")
    fun observe(): Flow<CatalogWithServers?>

    @Query("DELETE FROM servers")
    suspend fun clearServers()

    @Insert suspend fun insertServers(rows: List<ServerEntity>)
    @Insert suspend fun insertChannels(rows: List<ChannelEntity>)
    @Insert suspend fun insertMembers(rows: List<MemberEntity>)
    @Upsert suspend fun saveCatalog(row: CatalogEntity)
    @Upsert suspend fun saveEdit(row: EditEntity)
    @Query("SELECT * FROM server_edits WHERE serverId = :id")
    suspend fun edit(id: Int): EditEntity?
}

@Database(
    entities = [CatalogEntity::class, ServerEntity::class, ChannelEntity::class,
        MemberEntity::class, EditEntity::class],
    version = 2
)
internal abstract class ServerDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun open(context: Context, name: String = "servers.db"): ServerDatabase =
            Room.databaseBuilder(context, ServerDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
