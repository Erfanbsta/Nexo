package com.nexo.nativeapp

import com.nexo.nativeapp.connection.PingSession
import android.content.Context
import androidx.room.Room
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NexoDatabase
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.data.RoomProfileRepository
import com.nexo.nativeapp.nativeengine.NativeXrayOutboundLatencyTester
import com.nexo.nativeapp.nativeengine.NativeProfileConfigResolver
import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.nativeengine.NativeXrayAssetInstaller
import com.nexo.nativeapp.nativeengine.NativeGeoDataUpdater
import com.nexo.nativeapp.nativeengine.NativeXrayRoutingPolicy
import com.nexo.nativeapp.nativeengine.NativeXrayConfigAssembler
import com.nexo.nativeapp.nativeengine.NativeXraySessionConfigPreparer
import com.nexo.nativeapp.nativeengine.NativeLibXrayApi
import com.nexo.nativeapp.nativeengine.NativeVpnSessionPreparationUseCase
import com.nexo.nativeapp.nativeengine.NativeAuthenticatedPacketPathProbe
import com.nexo.nativeapp.nativeengine.NativeVpnSessionCoordinator
import com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession
import com.nexo.nativeapp.nativeengine.NativeXrayVpnEngineAdapter
import com.nexo.nativeapp.nativeengine.NativeXrayVpnService
import com.nexo.nativeapp.security.ProfileSecretStore
import com.nexo.nativeapp.connection.ConnectionController
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first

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
    // Inert until explicitly invoked from the GeoData settings UI; never schedules work itself.
    internal val nativeGeoDataUpdater = NativeGeoDataUpdater(appContext.filesDir) {
        val network = preferencesRepository.nativeNetworkPreferences.first()
        check(!network.routingRulesUnreadable) {
            "Saved routing rules could not be read; GeoData update was cancelled."
        }
        val customRules = NativeXrayRoutingPolicy.parse(network.routingRules)
        NativeGeoDataUpdater.GeoDataRequirements(
            geoIpCategories = setOf("private", "ir") + customRules
                .filter { it.value.startsWith("geoip:") }
                .map { it.value.removePrefix("geoip:") },
            geoSiteCategories = setOf("category-ir", "category-ads-all") + customRules
                .filter { it.value.startsWith("geosite:") }
                .map { it.value.removePrefix("geosite:") },
        )
    }
    // One process-wide libXray binding is shared by config validation, pingBatch and VPN runtime.
    internal val nativeLibXrayApi = NativeLibXrayApi()
    val nativeProfileConfigResolver = NativeProfileConfigResolver(profileRepository, profileSecretStore)
    val nativeXrayConfigAssembler = NativeXrayConfigAssembler()
    val nativeXraySessionConfigPreparer = NativeXraySessionConfigPreparer(
        assembler = nativeXrayConfigAssembler,
        libXray = nativeLibXrayApi,
        assetInstaller = nativeXrayAssetInstaller,
    )
    val nativeProfileConfigValidation = NativeProfileConfigValidationUseCase(
        resolver = nativeProfileConfigResolver,
        configAssembler = nativeXrayConfigAssembler,
        libXray = nativeLibXrayApi,
        assetInstaller = nativeXrayAssetInstaller,
    )
    val nativeVpnSessionPreparation = NativeVpnSessionPreparationUseCase(
        selectedProfileId = preferencesRepository.selectedProfileId,
        blockedApplications = preferencesRepository.blockedApplications,
        networkPreferences = preferencesRepository.nativeNetworkPreferences,
        perAppProxyEnabled = preferencesRepository.perAppProxyEnabled,
        bypassSelectedApps = preferencesRepository.bypassApplications,
        proxySettings = preferencesRepository.proxySettings,
        resolver = nativeProfileConfigResolver,
        xrayConfigPreparer = nativeXraySessionConfigPreparer,
        profileDisplayName = { id -> profileRepository.findById(id)?.displayName },
    )

    // Inert readiness verifier; it performs no network request until verify() is called.
    val nativeAuthenticatedPacketPathProbe = NativeAuthenticatedPacketPathProbe()

    internal val nativeXrayOutboundLatencyTester = NativeXrayOutboundLatencyTester(
        resolver = nativeProfileConfigResolver,
        assembler = nativeXrayConfigAssembler,
        libXray = nativeLibXrayApi,
    )

    internal val pingSession = PingSession(nativeXrayOutboundLatencyTester, applicationScope)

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
        sessionName: String = "Nexo",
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
