package com.nexo.nativeapp

import android.content.Context
import androidx.room.Room
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NexoDatabase
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.data.RoomProfileRepository
import com.nexo.nativeapp.nativeengine.NativeProfileConfigResolver
import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.nativeengine.NativeXrayAssetInstaller
import com.nexo.nativeapp.nativeengine.NativeXrayConfigAssembler
import com.nexo.nativeapp.nativeengine.NativeXrayConfigValidator
import com.nexo.nativeapp.security.ProfileSecretStore
import java.io.File

class NexoAppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database: NexoDatabase = Room.databaseBuilder(
        appContext,
        NexoDatabase::class.java,
        "nexo_native_metadata.db",
    ).addMigrations(NexoDatabase.MIGRATION_1_2).build()

    val profileRepository: ProfileRepository = RoomProfileRepository(database.profileDao(), database)
    val preferencesRepository = AppPreferencesRepository(appContext)
    val profileSecretStore = ProfileSecretStore()

    // These are preparation/validation components only. They do not create a VpnService,
    // start Xray traffic, or take ownership of the Flutter tunnel.
    val nativeXrayAssetInstaller = NativeXrayAssetInstaller(appContext)
    val nativeXrayConfigValidator = NativeXrayConfigValidator(
        nativeLibraryDir = File(appContext.applicationInfo.nativeLibraryDir),
        privateDirectory = appContext.noBackupFilesDir,
        assetInstaller = nativeXrayAssetInstaller,
    )
    val nativeProfileConfigResolver = NativeProfileConfigResolver(profileRepository, profileSecretStore)
    val nativeXrayConfigAssembler = NativeXrayConfigAssembler()
    val nativeProfileConfigValidation = NativeProfileConfigValidationUseCase(
        nativeProfileConfigResolver,
        nativeXrayConfigAssembler,
        nativeXrayConfigValidator,
    )
}
