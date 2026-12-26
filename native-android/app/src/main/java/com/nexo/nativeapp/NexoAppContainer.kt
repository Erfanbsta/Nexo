package com.nexo.nativeapp

import android.content.Context
import androidx.room.Room
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NexoDatabase
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.data.RoomProfileRepository
import com.nexo.nativeapp.nativeengine.NativeRuntimeChildProcess
import com.nexo.nativeapp.nativeengine.NativeXrayRuntimeLauncher
import com.nexo.nativeapp.nativeengine.NativeXrayOutboundLatencyTester
import com.nexo.nativeapp.nativeengine.NativeTun2SocksRuntimeLauncher
import com.nexo.nativeapp.nativeengine.NativeProfileConfigResolver
import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.nativeengine.NativeXrayAssetInstaller
import com.nexo.nativeapp.nativeengine.NativeXrayConfigAssembler
import com.nexo.nativeapp.nativeengine.NativeXrayConfigValidator
import com.nexo.nativeapp.nativeengine.NativeXraySessionConfigPreparer
import com.nexo.nativeapp.nativeengine.NativeLibXrayApi
import com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase
import com.nexo.nativeapp.nativeengine.NativeAuthenticatedPacketPathProbe
import com.nexo.nativeapp.nativeengine.NativeVpnSessionCoordinator
import com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession
import com.nexo.nativeapp.nativeengine.NativeXrayVpnEngineAdapter
import com.nexo.nativeapp.nativeengine.NativeXrayVpnService
import com.nexo.nativeapp.security.ProfileSecretStore
import java.io.File
import com.nexo.nativeapp.connection.ConnectionController
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class NexoAppContainer(context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val appContext = context.applicationContext
    private val database: NexoDatabase = Room.databaseBuilder(
        appContext,
        NexoDatabase::class.java,
        "nexo_native_metadata.db",
    ).addMigrations(NexoDatabase.MIGRATION_1_2, NexoDatabase.MIGRATION_2_3).build()

    val profileRepository: ProfileRepository = RoomProfileRepository(database.profileDao(), database)
    val profileSecretStore = ProfileSecretStore()
    val preferencesRepository = AppPreferencesRepository(appContext, profileSecretStore)

    // These are preparation/validation components only. They do not create a VpnService
    // or start Xray traffic; the bound Native session coordinator owns runtime startup.
    val nativeXrayAssetInstaller = NativeXrayAssetInstaller(appContext)
    // One process-wide libXray binding is shared by config validation, pingBatch and VPN runtime.
    internal val nativeLibXrayApi = NativeLibXrayApi()
    val nativeXrayConfigValidator = NativeXrayConfigValidator(
        nativeLibraryDir = File(appContext.applicationInfo.nativeLibraryDir),
        privateDirectory = appContext.noBackupFilesDir,
        assetInstaller = nativeXrayAssetInstaller,
    )
    val nativeProfileConfigResolver = NativeProfileConfigResolver(profileRepository, profileSecretStore)
    val nativeXrayConfigAssembler = NativeXrayConfigAssembler()
    val nativeXraySessionConfigPreparer = NativeXraySessionConfigPreparer(
        assembler = nativeXrayConfigAssembler,
        validator = nativeXrayConfigValidator,
        libXray = nativeLibXrayApi,
        assetInstaller = nativeXrayAssetInstaller,
    )
    val nativeProfileConfigValidation = NativeProfileConfigValidationUseCase(
        nativeProfileConfigResolver,
        nativeXrayConfigAssembler,
        nativeXrayConfigValidator,
    )
    val nativeVpnSessionPreparation = NativeVpnSessionPreparationUseCase(
        selectedProfileId = preferencesRepository.selectedProfileId,
        blockedApplications = preferencesRepository.blockedApplications,
        networkPreferences = preferencesRepository.nativeNetworkPreferences,
        resolver = nativeProfileConfigResolver,
        xrayConfigPreparer = nativeXraySessionConfigPreparer,
    )

    // Inert readiness verifier; it performs no network request until verify() is called.
    val nativeAuthenticatedPacketPathProbe = NativeAuthenticatedPacketPathProbe()

    // Launcher objects are inert factories; constructing the app graph does not
    // start a process or claim the Native VPN tunnel.
    private val nativeRuntimeProcessSupervisor = NativeRuntimeChildProcess(
        nativeLibraryDir = File(appContext.applicationInfo.nativeLibraryDir),
        workingDirectory = appContext.noBackupFilesDir,
    )
    internal val nativeXrayRuntimeLauncher = NativeXrayRuntimeLauncher(
        processSupervisor = nativeRuntimeProcessSupervisor,
        assetInstaller = nativeXrayAssetInstaller,
        configValidator = nativeXrayConfigValidator,
    )
    internal val nativeTun2SocksRuntimeLauncher = NativeTun2SocksRuntimeLauncher(
        processSupervisor = nativeRuntimeProcessSupervisor,
        privateDirectory = appContext.noBackupFilesDir,
    )
    internal val nativeXrayOutboundLatencyTester = NativeXrayOutboundLatencyTester(
        resolver = nativeProfileConfigResolver,
        assembler = nativeXrayConfigAssembler,
        libXray = nativeLibXrayApi,
    )

    /** Created on first UI use and kept for the life of the process. */
    val connectionController: ConnectionController by lazy {
        ConnectionController(createNativeVpnConnectionSession(), applicationScope)
    }

    val subscriptionSources by lazy { NativeSubscriptionSourceRepository(appContext, profileSecretStore, profileRepository) }

    /**
     * Creates a coordinator after the UI has obtained VPN consent and bound to the
     * single NativeXrayVpnService instance. Each connect(prepared) supplies a fresh
     * typed profile/policy snapshot; construction itself is completely inert.
     */
    internal fun createNativeVpnSessionCoordinator(
        service: NativeXrayVpnService,
        sessionName: String,
    ): NativeVpnSessionCoordinator = NativeVpnSessionCoordinator(
        NativeXrayVpnEngineAdapter(
            service = service,
            sessionName = sessionName,
            libXray = nativeLibXrayApi,
            packetPathProbe = nativeAuthenticatedPacketPathProbe,
        ),
    )

    /**
     * Creates an inert process-owned Native connection session. The session
     * does not request consent, bind the service, or start a tunnel until the
     * caller explicitly invokes connect() with an ActivityResult consent launcher.
     */
    internal fun createNativeVpnConnectionSession(
        sessionName: String = "Nexo Native VPN",
    ): NativeVpnConnectionSession {
        require(sessionName.isNotBlank())
        return NativeVpnConnectionSession(
            context = appContext,
            preparation = nativeVpnSessionPreparation,
            coordinatorFactory = { service ->
                createNativeVpnSessionCoordinator(service, sessionName)
            },
        )
    }
}
