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
    suspend fun move(id: String, direction: Int) { throw UnsupportedOperationException("Profile reordering is not supported by this repository.") }
    suspend fun remove(id: String)
    suspend fun clear()
    suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity)
    suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity?
    suspend fun existingProfileIds(): Set<String>
    suspend fun findById(id: String): ProfileReference? = observeProfiles().first().firstOrNull { it.id == id }
}
