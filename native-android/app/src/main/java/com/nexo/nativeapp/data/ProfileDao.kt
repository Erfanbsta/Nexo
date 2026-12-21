package com.nexo.nativeapp.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile_references ORDER BY sortOrder ASC, displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ProfileEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity)
    @Query("DELETE FROM profile_references WHERE id = :id")
    suspend fun deleteById(id: String)
    @Query("DELETE FROM profile_references")
    suspend fun deleteAll()
}
