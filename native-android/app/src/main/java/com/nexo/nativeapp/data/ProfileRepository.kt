package com.nexo.nativeapp.data
import androidx.room.withTransaction
import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
interface ProfileRepository {
    fun observeProfiles(): Flow<List<ProfileReference>>
    suspend fun save(profile: ProfileReference)
    suspend fun saveBatch(profiles: List<ProfileReference>) { profiles.forEach { save(it) } }
    suspend fun move(id: String, direction: Int)
    suspend fun remove(id: String)
    suspend fun clear()
    suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity)
    suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity?
    suspend fun existingProfileIds(): Set<String>
    suspend fun findById(id: String): ProfileReference? = observeProfiles().first().firstOrNull { it.id == id }
}
class RoomProfileRepository(private val dao: ProfileDao, private val database: NexoDatabase) : ProfileRepository {
    override fun observeProfiles(): Flow<List<ProfileReference>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }
    override suspend fun save(profile: ProfileReference) {
        require(profile.isValid()) { "Invalid profile metadata." }
        dao.upsert(profile.toEntity())
    }
    override suspend fun saveBatch(profiles: List<ProfileReference>) {
        require(profiles.all { it.isValid() }) { "Invalid profile metadata in import batch." }
        database.withTransaction { dao.insertProfiles(profiles.map { it.toEntity() }) }
    }
    override suspend fun move(id: String, direction: Int) {
        require(direction == -1 || direction == 1) { "Move direction must be -1 or 1." }
        database.withTransaction {
            val ordered = dao.observeAll().first()
            val currentIndex = ordered.indexOfFirst { it.id == id }
            require(currentIndex >= 0) { "Profile was not found." }
            val targetIndex = currentIndex + direction
            require(targetIndex in ordered.indices) { "Profile is already at the list boundary." }
            val reordered = ordered.toMutableList().apply {
                val current = removeAt(currentIndex)
                add(targetIndex, current)
            }
            reordered.forEachIndexed { index, profile -> dao.updateSortOrder(profile.id, index) }
        }
    }
    override suspend fun remove(id: String) = dao.deleteById(id)
    override suspend fun clear() = dao.deleteAll()
    override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) {
        require(profiles.all { it.isValid() }) { "Invalid profile metadata in migration batch." }
        database.withTransaction { dao.commitMigration(profiles.map { it.toEntity() }, migrationRecord) }
    }
    override suspend fun getMigrationRecord(migrationId: String) = dao.getMigrationRecord(migrationId)
    override suspend fun existingProfileIds(): Set<String> = dao.getAllProfileIds().toSet()
    override suspend fun findById(id: String): ProfileReference? = dao.getById(id)?.toDomain()
    private fun ProfileEntity.toDomain() = ProfileReference(id, displayName, secretKey, sortOrder, groupName)
    private fun ProfileReference.toEntity() = ProfileEntity(id, displayName, secretKey, sortOrder, groupName)
}
