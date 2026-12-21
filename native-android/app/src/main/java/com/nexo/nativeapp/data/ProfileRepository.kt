package com.nexo.nativeapp.data
import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
interface ProfileRepository {
    fun observeProfiles(): Flow<List<ProfileReference>>
    suspend fun save(profile: ProfileReference)
    suspend fun remove(id: String)
    suspend fun clear()
}
class RoomProfileRepository(private val dao: ProfileDao) : ProfileRepository {
    override fun observeProfiles(): Flow<List<ProfileReference>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }
    override suspend fun save(profile: ProfileReference) {
        require(profile.isValid()) { "Invalid profile metadata." }
        dao.upsert(profile.toEntity())
    }
    override suspend fun remove(id: String) = dao.deleteById(id)
    override suspend fun clear() = dao.deleteAll()
    private fun ProfileEntity.toDomain() = ProfileReference(id, displayName, secretKey, sortOrder, groupName)
    private fun ProfileReference.toEntity() = ProfileEntity(id, displayName, secretKey, sortOrder, groupName)
}
