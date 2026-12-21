package com.nexo.nativeapp.data
import androidx.room.Database
import androidx.room.RoomDatabase
@Database(entities = [ProfileEntity::class], version = 1, exportSchema = true)
abstract class NexoDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
}
