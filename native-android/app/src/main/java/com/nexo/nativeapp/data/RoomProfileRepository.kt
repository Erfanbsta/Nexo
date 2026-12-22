package com.nexo.nativeapp.data

import androidx.room.withTransaction
import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Room-backed profile metadata repository. Encrypted profile payloads are stored as ciphertext only. */
class RoomProfileRepository(
    private val dao: ProfileDao,
    private val database: NexoDatabase,
) : ProfileRepository {
    override fun observeProfiles(): Flow<List<ProfileReference>> =
        dao.observeAll().map { rows -> rows.map(ProfileEntity::toReference) }

    override suspend fun save(profile: ProfileReference) {
        require(profile.isValid()) { "Invalid profile metadata." }
        dao.upsert(profile.toEntity())
    }

    override suspend fun saveBatch(profiles: List<ProfileReference>) {
        require(profiles.all(ProfileReference::isValid)) { "One or more profiles are invalid." }
        database.withTransaction {
            profiles.forEach { dao.upsert(it.toEntity()) }
        }
    }

    override suspend fun move(id: String, direction: Int) {
        require(direction == -1 || direction == 1) { "Direction must be -1 or 1." }
        database.withTransaction {
            val current = dao.observeAll().firstSnapshot()
            val index = current.indexOfFirst { it.id == id }
            if (index < 0) return@withTransaction
            val target = index + direction
            if (target !in current.indices) return@withTransaction
            val reordered = current.toMutableList().apply {
                add(target, removeAt(index))
            }
            reordered.forEachIndexed { position, profile ->
                dao.updateSortOrder(profile.id, position)
            }
        }
    }

    override suspend fun remove(id: String) = dao.deleteById(id)

    override suspend fun clear() = dao.deleteAll()

    override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) {
        require(profiles.all(ProfileReference::isValid)) { "One or more imported profiles are invalid." }
        require(migrationRecord.importedCount == profiles.size) { "Migration count does not match imported profiles." }
        database.withTransaction {
            dao.commitMigration(profiles.map(ProfileReference::toEntity), migrationRecord)
        }
    }

    override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? =
        dao.getMigrationRecord(migrationId)

    override suspend fun existingProfileIds(): Set<String> = dao.getAllProfileIds().toSet()

    private fun ProfileEntity.toReference() = ProfileReference(
        id = id,
        displayName = displayName,
        secretKey = secretKey,
        sortOrder = sortOrder,
        groupName = groupName,
    )

    private fun ProfileReference.toEntity() = ProfileEntity(
        id = id,
        displayName = displayName,
        secretKey = secretKey,
        sortOrder = sortOrder,
        groupName = groupName,
    )
}
