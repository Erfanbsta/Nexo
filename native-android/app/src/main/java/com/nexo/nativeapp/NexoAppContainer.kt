package com.nexo.nativeapp
import android.content.Context
import androidx.room.Room
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NexoDatabase
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.data.RoomProfileRepository
import com.nexo.nativeapp.security.ProfileSecretStore
/** Lightweight composition root. Keep concrete platform dependencies out of domain/UI code. */
class NexoAppContainer(context: Context) {
    private val database: NexoDatabase = Room.databaseBuilder(
        context.applicationContext,
        NexoDatabase::class.java,
        "nexo_native_metadata.db",
    ).build()
    val profileRepository: ProfileRepository = RoomProfileRepository(database.profileDao())
    val preferencesRepository = AppPreferencesRepository(context.applicationContext)
    val profileSecretStore = ProfileSecretStore()
}
