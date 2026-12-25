package com.nexo.nativeapp.data
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "profile_references")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val secretKey: String,
    val sortOrder: Int,
    val groupName: String?,
    @ColumnInfo(defaultValue = "'Local'") val protocol: String = "Local",
    @ColumnInfo(defaultValue = "NULL") val subscriptionSourceId: String? = null,
)
