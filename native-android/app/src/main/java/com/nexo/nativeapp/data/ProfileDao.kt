package com.nexo.nativeapp.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile_references ORDER BY sortOrder ASC, displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ProfileEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProfiles(profiles: List<ProfileEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMigrationRecord(record: MigrationRecordEntity)
    @Query("SELECT * FROM migration_records WHERE migrationId = :migrationId LIMIT 1")
    suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity?
    @Query("SELECT * FROM profile_references WHERE id = :id LIMIT 1")\n    suspend fun getById(id: String): ProfileEntity?\n    @Query("SELECT id FROM profile_references")
    suspend fun getAllProfileIds(): List<String>
    @Query("DELETE FROM profile_references WHERE id = :id")
    suspend fun deleteById(id: String)
    @Query("DELETE FROM profile_references")
    suspend fun deleteAll()
    @Transaction
    suspend fun commitMigration(profiles: List<ProfileEntity>, record: MigrationRecordEntity) {
        insertProfiles(profiles)
        insertMigrationRecord(record)
    }
}
