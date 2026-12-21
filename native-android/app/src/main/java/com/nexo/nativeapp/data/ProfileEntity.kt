package com.nexo.nativeapp.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "profile_references")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val secretKey: String,
    val sortOrder: Int,
    val groupName: String?,
)
