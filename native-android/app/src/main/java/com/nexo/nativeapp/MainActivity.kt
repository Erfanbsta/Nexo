package com.nexo.nativeapp

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.domain.filterAndSortProfiles
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeProfileEditor
import com.nexo.nativeapp.nativeengine.NativeXrayRuntimeProbe
import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeProfileExporter
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.migration.NativeProfileShareIntentParser
import com.nexo.nativeapp.migration.NativeSubscriptionContentParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as NexoNativeApplication).container }
    private var nativeConnectionSession: com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession? = null
    private fun getNativeConnectionSession() = nativeConnectionSession
        ?: container.createNativeVpnConnectionSession().also { nativeConnectionSession = it }
    private val nativeSessionCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSharedProfileLink by mutableStateOf<String?>(null)
    private var nativeNavController: androidx.navigation.NavHostController? = null

    override fun onRetainCustomNonConfigurationInstance(): Any? =
        nativeConnectionSession

    override fun onDestroy() {
        // A configuration change recreates the Activity, not the VPN session.
        // The new Activity receives the same session through the retained
        // non-configuration instance, so do not stop a healthy tunnel on rotation.
        // A real finish still owns teardown and releases the explicit service binding.
        if (shouldCloseNativeVpnSessionOnDestroy(isChangingConfigurations)) {
            nativeConnectionSession?.let { session ->
                nativeSessionCleanupScope.launch {
                    try {
                        runCatching { session.close() }
                    } finally {
                        nativeSessionCleanupScope.cancel()
                    }
                }
            }
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSharedProfileLink = runCatching { NativeProfileShareIntentParser.extract(intent) }.getOrNull()
        pendingSharedProfileLink?.let { nativeNavController?.navigate("import-profile") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nativeConnectionSession = lastCustomNonConfigurationInstance as? com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession
        pendingSharedProfileLink = runCatching { NativeProfileShareIntentParser.extract(intent) }.getOrNull()
        setContent {
            val theme by container.preferencesRepository.theme.collectAsState(initial = ThemePreference.SYSTEM)
            val textScale by container.preferencesRepository.textScaleFactor.collectAsState(initial = 1f)
            NexoNativeTheme(theme, textScale) {
                val navController = rememberNavController()
                nativeNavController = navController
                var migrationRecoveryMessage by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    try {
                        val pending = withContext(Dispatchers.IO) {
                            container.preferencesRepository.readPendingLegacyMigration()
                        }
                        if (pending != null) {
                            val marker = withContext(Dispatchers.IO) {
                                container.profileRepository.getMigrationRecord(pending.migrationId)
                            }
                            val committed = marker != null &&
                                marker.snapshotSha256.equals(pending.snapshotSha256, ignoreCase = true) &&
                                marker.importedCount == pending.profileCount &&
                                marker.selectedProfileId == pending.selectedProfileId
                            if (committed) {
                                withContext(Dispatchers.IO) {
                                    container.preferencesRepository.selectNativeProfile(pending.selectedProfileId)
                                    pending.settings?.let { settings ->
                                        container.preferencesRepository.applyLegacySettings(settings)
                                    }
                                    container.preferencesRepository.clearPendingLegacyMigration()
                                }
                            } else if (marker == null) {
                                migrationRecoveryMessage =
                                    "An interrupted migration was found before its profile batch was committed. The original source-app data and its installed app remain untouched. Reopen Manage native profiles → Migrate Flutter data and settings, select the same JSON file and retry. You can export the retained encrypted backup from the Recovery section."
                            } else {
                                migrationRecoveryMessage =
                                    "The pending migration journal does not match the saved completion marker. No preferences were reapplied. Keep the original exported profile data and encrypted backup; do not retry with a different snapshot."
                            }
                        }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        migrationRecoveryMessage =
                            "A pending migration journal could not be verified. The original source-app data remains untouched; do not delete the original snapshot or recovery backup."
                    }
                }
                Scaffold { padding ->
                    NavHost(navController, startDestination = if (pendingSharedProfileLink != null) "import-profile" else "home", modifier = Modifier.padding(padding)) {
                        composable("home") {
                            HomeScreen(
                                profiles = container.profileRepository.observeProfiles(),
                                selectedProfileId = container.preferencesRepository.selectedProfileId,
                                onManageProfiles = { navController.navigate("profiles") },
                                onOpenSettings = { navController.navigate("settings") },
                                migrationRecoveryMessage = migrationRecoveryMessage,
                                connectionSession = getNativeConnectionSession(),
                            )
                        }
                        composable("profiles") {
                            NativeProfilesScreen(
                                profiles = container.profileRepository.observeProfiles(),
                                selectedProfileId = container.preferencesRepository.selectedProfileId,
                                onSelectProfile = { id ->
                                    require(container.profileRepository.findById(id) != null) { "Profile was not found." }
                                    container.preferencesRepository.selectNativeProfile(id)
                                },
                                onImportProfile = { navController.navigate("import-profile") },
                                onImportSubscription = { navController.navigate("import-subscription") },
                                onImportLegacySnapshot = { navController.navigate("legacy-migration") },
                                onValidateProfile = { id -> container.nativeProfileConfigValidation.validate(id) },
                                onEditProfile = { id -> navController.navigate("edit-profile/$id") },
                                onManageSubscriptionSources = { navController.navigate("subscription-sources") },
                                onExportProfile = { id ->
                                    withContext(Dispatchers.Default) {
                                        NativeProfileExporter(container.profileRepository, container.profileSecretStore).exportShareLink(id)
                                    }
                                },
                                onMoveProfile = { id, direction -> container.profileRepository.move(id, direction) },
                                onDuplicateProfile = { id ->
                                    withContext(Dispatchers.Default) {
                                        NativeProfileImporter(container.profileRepository, container.profileSecretStore).duplicateProfile(id)
                                    }
                                },
                                onRenameProfile = { id, name ->
                                    withContext(Dispatchers.Default) {
                                        NativeProfileEditor(container.profileRepository, container.profileSecretStore)
                                            .rename(id, name)
                                    }
                                },
                                onSetProfileGroup = { id, group ->
                                    withContext(Dispatchers.Default) {
                                        NativeProfileEditor(container.profileRepository, container.profileSecretStore)
                                            .updateGroup(id, group)
                                    }
                                },
                                onDeleteProfile = { id ->
                                    container.profileRepository.remove(id)
                                    if (container.preferencesRepository.selectedProfileId.first() == id) {
                                        container.preferencesRepository.selectNativeProfile(null)
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("import-profile") {
                            val initialLink = pendingSharedProfileLink.orEmpty()
                            LaunchedEffect(initialLink) {
                                if (initialLink.isNotBlank()) pendingSharedProfileLink = null
                            }
                            NativeProfileImportScreen(
                                importer = NativeProfileImporter(container.profileRepository, container.profileSecretStore),
                                initialLink = initialLink,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("edit-profile/{profileId}") { entry ->
                            val profileId = entry.arguments?.getString("profileId") ?: error("Profile ID is missing.")
                            val profileList by container.profileRepository.observeProfiles().collectAsState(initial = emptyList())
                            val profile = profileList.firstOrNull { it.id == profileId }
                            if (profile == null) {
                                Text("Loading profile…")
                            } else {
                                val plaintext = runCatching {
                                    require(profile.secretKey.length <= NativeProfilePayloadParser.MAX_ENCRYPTED_PAYLOAD_CHARS)
                                    val decrypted = container.profileSecretStore.decrypt(profile.secretKey)
                                    require(decrypted.size <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES)
                                    val storedPayload = try {
                                        decodeUtf8Strict(decrypted, "Stored profile payload is not valid UTF-8.")
                                    } finally {
                                        decrypted.fill(0)
                                    }
                                    val legacy = NativeLegacyProfilePayloadCodec.decodeOrNull(storedPayload)
                                    if (legacy != null) {
                                        require(
                                            legacy.id == profile.id &&
                                                legacy.displayName == profile.displayName &&
                                                legacy.groupName == profile.groupName
                                        ) { "Stored legacy profile metadata does not match its Native profile record." }
                                    }
                                    legacy?.uri ?: storedPayload
                                }.getOrNull()
                                if (plaintext == null) {
                                    Text("Stored profile could not be decoded safely; editing is disabled.")
                                } else {
                                    NativeProfileEditScreen(
                                        profileName = profile.displayName,
                                        initialPayload = plaintext,
                                        onSave = { payload ->
                                            withContext(Dispatchers.Default) {
                                                NativeProfileEditor(container.profileRepository, container.profileSecretStore).updatePayload(profileId, payload)
                                            }
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }
                            }
                        }
                        composable("legacy-migration") {
                            NativeLegacyMigrationScreen(
                                repository = container.profileRepository,
                                cipher = container.profileSecretStore,
                                onMigrationStarting = { pending ->
                                    withContext(Dispatchers.IO) {
                                        container.preferencesRepository.savePendingLegacyMigration(pending)
                                    }
                                },
                                onMigrationComplete = { selectedId, legacySettings ->
                                    withContext(Dispatchers.IO) {
                                        container.preferencesRepository.selectNativeProfile(selectedId)
                                        if (legacySettings != null) {
                                            container.preferencesRepository.applyLegacySettings(legacySettings)
                                        }
                                        container.preferencesRepository.clearPendingLegacyMigration()
                                    }
                                    migrationRecoveryMessage = null
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("subscription-sources") {
                            NativeSubscriptionSourcesScreen(
                                sources = NativeSubscriptionSourceRepository(this@MainActivity, container.profileSecretStore),
                                fetcher = NativeSubscriptionFetcher(),
                                importer = NativeSubscriptionImporter(container.profileRepository, container.profileSecretStore),
                                subscriptionUserAgent = container.preferencesRepository.migratedSubscriptionUserAgent,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("import-subscription") {
                            NativeSubscriptionImportScreen(
                                importer = NativeSubscriptionImporter(container.profileRepository, container.profileSecretStore),
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("settings") {
                            NativeSettingsScreen(
                                preferences = container.preferencesRepository,
                                onBack = { navController.popBackStack() },
                                onOpenNetworkSettings = { navController.navigate("network-settings") },
                                onOpenAbout = { navController.navigate("about") },
                            )
                        }
                        composable("network-settings") {
                            NativeNetworkSettingsScreen(
                                preferences = container.preferencesRepository,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("about") {
                            NativeAboutScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    onManageProfiles: () -> Unit,
    onOpenSettings: () -> Unit,
    migrationRecoveryMessage: String?,
    connectionSession: com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val selectedProfile = profileList.firstOrNull { it.id == selectedId }
    val connectionState by connectionSession.state.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingConsent by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var connectionMessage by remember { mutableStateOf<String?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pendingConsent?.complete(result.resultCode == android.app.Activity.RESULT_OK)
        pendingConsent = null
    }
    val connected = connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected
    val busy = connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting ||
        connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting
    val statusTitle = when (connectionState) {
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnected -> "Not connected"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting -> "Connecting"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected -> "Connected"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting -> "Disconnecting"
        is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed -> "Connection failed"
    }
    val statusDescription = when (connectionState) {
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnected -> if (selectedProfile == null) "Import a profile and select it before connecting." else "Your selected profile is ready. Connect to start the Native VPN session."
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting -> "Preparing the Native runtime and verifying the packet path…"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected -> "The authenticated packet path is verified."
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting -> "Stopping the VPN session and releasing its resources…"
        is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed -> "The session could not be established or recovered. You can safely retry."
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Nexo", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                    Text("Native Android", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onOpenSettings) { Text("Settings") }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(shape = CircleShape, color = if (connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                        Text(
                            if (connected) "VPN ACTIVE" else if (busy) "PLEASE WAIT" else "VPN STATUS",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (connected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(statusTitle, style = MaterialTheme.typography.headlineMedium)
                    Text(statusDescription, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && !connected && selectedProfile != null,
                        onClick = {
                            connectionMessage = null
                            scope.launch {
                                val result = connectionSession.connect { consentIntent ->
                                    val deferred = CompletableDeferred<Boolean>()
                                    pendingConsent = deferred
                                    consentLauncher.launch(consentIntent)
                                    deferred.await()
                                }
                                connectionMessage = when (result) {
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.Connected -> null
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.AlreadyConnected -> "Native VPN is already connected."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.ConsentRequired -> "Android VPN consent is required."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.StartFailed -> "Native VPN could not start. Check the runtime and profile, then retry."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.SessionClosed -> "Native VPN session is no longer available."
                                    is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.PreparationFailed -> "The selected profile or Native runtime failed validation."
                                }
                            }
                        },
                    ) { Text(if (connectionState is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed) "Retry connection" else if (busy) "Connecting…" else "Connect") }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = connected,
                        onClick = {
                            connectionMessage = null
                            scope.launch {
                                runCatching { connectionSession.disconnect() }
                                    .onFailure { connectionMessage = "VPN cleanup could not be confirmed. Keep the app open and retry disconnect." }
                            }
                        },
                    ) { Text("Disconnect") }
                    connectionMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Your profiles", style = MaterialTheme.typography.titleLarge)
                        Text(profileList.size.toString(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        when {
                            profileList.isEmpty() -> "No profiles yet. Import a server link or subscription to get started."
                            selectedProfile == null -> "No profile is selected. Choose one before connecting."
                            else -> "Selected: " + selectedProfile.displayName
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(modifier = Modifier.fillMaxWidth(), onClick = onManageProfiles) {
                        Text(if (profileList.isEmpty()) "Add your first profile" else "Manage profiles")
                    }
                }
            }
            migrationRecoveryMessage?.let {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(20.dp)) {
                    Text(it, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            Text(
                "Nexo uses the Native Android VPN service and Xray runtime. Connection status is shown as active only after the authenticated packet-path check succeeds.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NativeProfilesScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    onSelectProfile: suspend (String) -> Unit,
    onImportProfile: () -> Unit,
    onImportSubscription: () -> Unit,
    onImportLegacySnapshot: () -> Unit,
    onValidateProfile: suspend (String) -> NativeProfileConfigValidationUseCase.Outcome,
    onManageSubscriptionSources: () -> Unit,
    onEditProfile: (String) -> Unit,
    onExportProfile: suspend (String) -> String,
    onMoveProfile: suspend (String, Int) -> Unit,
    onDuplicateProfile: suspend (String) -> Unit,
    onRenameProfile: suspend (String, String) -> Unit,
    onSetProfileGroup: suspend (String, String) -> Unit,
    onDeleteProfile: suspend (String) -> Unit,
    onBack: () -> Unit,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<ProfileReference?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var moveMessage by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ProfileReference?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    var groupTarget by remember { mutableStateOf<ProfileReference?>(null) }
    var groupValue by remember { mutableStateOf("") }
    var groupError by remember { mutableStateOf<String?>(null) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    var validatingProfileId by remember { mutableStateOf<String?>(null) }
    var profileActionError by remember { mutableStateOf<String?>(null) }
    var profileSearch by remember { mutableStateOf("") }
    var sortProfilesByName by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val visibleProfiles = remember(profileList, profileSearch, sortProfilesByName) {
        filterAndSortProfiles(profileList, profileSearch, sortProfilesByName)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Native profiles", style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = onBack) { Text("Done") }
            }
            TextField(
                value = profileSearch,
                onValueChange = { profileSearch = it.take(120) },
                label = { Text("Search profiles and groups") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(onClick = { sortProfilesByName = !sortProfilesByName }) {
                Text(if (sortProfilesByName) "Sort: name (A–Z)" else "Sort: saved order")
            }
            Text("Showing ${visibleProfiles.size} of ${profileList.size} profiles", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onImportProfile) { Text("Import profile link") }
            OutlinedButton(onClick = onImportSubscription) { Text("Import subscription content") }
            OutlinedButton(onClick = onManageSubscriptionSources) { Text("Manage HTTPS subscription sources") }
            OutlinedButton(onClick = onImportLegacySnapshot) { Text("Migrate Flutter profile snapshot") }
            if (profileList.isEmpty()) {
                Text("No profiles have been imported into Native storage.")
            } else if (visibleProfiles.isEmpty()) {
                Text("No profiles match “$profileSearch”.")
            } else {
                visibleProfiles.forEach { profile ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                            if (selectedId == profile.id) {
                                Text("Selected (metadata only)", style = MaterialTheme.typography.labelMedium)
                            }
                            profile.groupName?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        onSelectProfile(profile.id)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        profileActionError = failure.message ?: "Could not select this profile."
                                    }
                                }
                            }) {
                                Text(if (selectedId == profile.id) "Selected" else "Select")
                            }
                            if (!sortProfilesByName) {
                                TextButton(onClick = { scope.launch { try { onMoveProfile(profile.id, -1); moveMessage = "Profile order updated." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { moveMessage = failure.message ?: "Could not move profile." } } }) { Text("Move up") }
                                TextButton(onClick = { scope.launch { try { onMoveProfile(profile.id, 1); moveMessage = "Profile order updated." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { moveMessage = failure.message ?: "Could not move profile." } } }) { Text("Move down") }
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        onDuplicateProfile(profile.id)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        profileActionError = failure.message ?: "Could not duplicate this profile."
                                    }
                                }
                            }) { Text("Duplicate") }
                            TextButton(onClick = { onEditProfile(profile.id) }) { Text("Edit config") }
                            TextButton(
                                enabled = validatingProfileId == null,
                                onClick = {
                                    validatingProfileId = profile.id
                                    scope.launch {
                                        validationMessage = try {
                                            when (onValidateProfile(profile.id)) {
                                                NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine ->
                                                    "Xray accepted this profile configuration. No VPN connection was started."
                                                NativeProfileConfigValidationUseCase.Outcome.ProfileResolutionFailed ->
                                                    "The encrypted profile could not be resolved safely."
                                                NativeProfileConfigValidationUseCase.Outcome.InvalidConfig ->
                                                    "The profile configuration is empty or invalid."
                                                NativeProfileConfigValidationUseCase.Outcome.UnsupportedFeature ->
                                                    "This config uses an Xray feature or field combination that Native Nexo does not support yet."
                                                NativeProfileConfigValidationUseCase.Outcome.SessionAssemblyFailed ->
                                                    "Native could not prepare a private local SOCKS endpoint for this profile."
                                                NativeProfileConfigValidationUseCase.Outcome.ConfigTooLarge ->
                                                    "The profile configuration exceeds the size limit."
                                                NativeProfileConfigValidationUseCase.Outcome.RuntimeUnavailable ->
                                                    "The packaged Xray runtime is unavailable."
                                                NativeProfileConfigValidationUseCase.Outcome.AssetsUnavailable ->
                                                    "Required private Xray geodata assets could not be prepared."
                                                NativeProfileConfigValidationUseCase.Outcome.ValidationStorageFailure ->
                                                    "Private validation storage failed or could not be cleaned."
                                                NativeProfileConfigValidationUseCase.Outcome.EngineTestTimedOut ->
                                                    "Xray configuration validation timed out."
                                                NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig ->
                                                    "Xray rejected this profile configuration."
                                            }
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            "Native profile validation failed safely."
                                        } finally {
                                            validatingProfileId = null
                                        }
                                    }
                                },
                            ) { Text(if (validatingProfileId == profile.id) "Testing…" else "Test Xray config") }
                            TextButton(onClick = { renameTarget = profile; renameValue = profile.displayName; renameError = null }) { Text("Rename") }
                            TextButton(onClick = { groupTarget = profile; groupValue = profile.groupName.orEmpty(); groupError = null }) { Text("Group") }
                            TextButton(onClick = { scope.launch { try { clipboard.setText(AnnotatedString(onExportProfile(profile.id))); exportMessage = "Profile payload copied. It contains sensitive server credentials; share only with trusted recipients." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { exportMessage = failure.message ?: "Export failed." } } }) { Text("Export profile") }
                            TextButton(onClick = { pendingDelete = profile }) { Text("Delete") }
                        }
                    }
                    }
                }
            }
            Text(
                "This screen manages Native profile metadata and encrypted profile import/export. " +
                    "Xray config testing checks engine acceptance only; it never activates a VPN connection.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onBack) { Text("Back") }
        }
    }

    renameTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename profile") },
            text = { Column { TextField(value = renameValue, onValueChange = { renameValue = it; renameError = null }, label = { Text("Profile name") }, singleLine = true); renameError?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
            confirmButton = { TextButton(onClick = {
                val name = renameValue.trim()
                if (name.isBlank() || name.length > 120) { renameError = "Name must contain 1–120 characters." }
                else { scope.launch { try { onRenameProfile(profile.id, name); renameTarget = null } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { renameError = failure.message ?: "Rename failed." } } }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
        )
    }
    groupTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { groupTarget = null },
            title = { Text("Profile group") },
            text = { Column { TextField(value = groupValue, onValueChange = { groupValue = it.take(120); groupError = null }, label = { Text("Group name (blank clears)") }, singleLine = true); groupError?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
            confirmButton = { TextButton(onClick = {
                val group = groupValue.trim()
                if (group.length > 120) groupError = "Group name must be at most 120 characters."
                else { scope.launch { try { onSetProfileGroup(profile.id, group); groupTarget = null } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { groupError = failure.message ?: "Group update failed." } } }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { groupTarget = null }) { Text("Cancel") } },
        )
    }
    validationMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { validationMessage = null },
            title = { Text("Native Xray config test") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { validationMessage = null }) { Text("OK") } },
        )
    }
    moveMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { moveMessage = null },
            title = { Text("Profile ordering") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { moveMessage = null }) { Text("OK") } },
        )
    }
    exportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { exportMessage = null },
            title = { Text("Profile export") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { exportMessage = null }) { Text("OK") } },
        )
    }
    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete native profile?") },
            text = {
                Text(
                    "Remove \"${profile.displayName}\" from Native profile metadata? " +
                        "This does not modify existing Native profiles or start/change the Native VPN connection."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch {
                        try {
                            onDeleteProfile(profile.id)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            profileActionError = failure.message ?: "Could not delete this profile."
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
    profileActionError?.let { message ->
        AlertDialog(
            onDismissRequest = { profileActionError = null },
            title = { Text("Profile action failed") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { profileActionError = null }) { Text("OK") } },
        )
    }
}


@Composable
private fun NativeSubscriptionImportScreen(
    importer: NativeSubscriptionImporter,
    onBack: () -> Unit,
) {
    var content by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var loadingFile by remember { mutableStateOf(false) }
    var loadingClipboard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val openSubscriptionDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                                    "Subscription file is too large (maximum 1 MB)."
                                }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        } ?: error("Could not read selected subscription file.")
                        try {
                            decodeUtf8Strict(bytes, "Selected subscription file is not valid UTF-8.")
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    withContext(Dispatchers.Default) { NativeSubscriptionContentParser.parse(loaded) }
                    content = loaded
                    error = null
                    result = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not load subscription content."
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Import subscription", style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = onBack) { Text("Done") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Paste already-downloaded plain-text or Base64 VLESS subscription content. " +
                    "All entries are validated and encrypted before an atomic metadata import. " +
                    "This screen does not fetch a URL, refresh a subscription, or connect VPN.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing, onClick = { openSubscriptionDocument.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Open subscription file") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingClipboard, onClick = {
                val clipboardText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipboardText.isBlank()) {
                    error = "Clipboard is empty."
                } else {
                    loadingClipboard = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.Default) { NativeSubscriptionContentParser.parse(clipboardText) }
                            content = clipboardText
                            error = null
                            result = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Clipboard does not contain valid subscription content."
                        } finally {
                            loadingClipboard = false
                        }
                    }
                }
            }) { Text(if (loadingClipboard) "Checking clipboard…" else "Paste from clipboard") }
            TextField(
                value = content,
                onValueChange = { content = it.takeUtf8Bytes(NativeSubscriptionContentParser.MAX_CONTENT_BYTES); error = null; result = null },
                label = { Text("Subscription content") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 5,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(enabled = !importing && content.isNotBlank(), onClick = {
                importing = true
                error = null
                result = null
                scope.launch {
                    try {
                        val imported = withContext(Dispatchers.Default) { importer.importContent(content) }
                        result = "Imported ${imported.size} profiles into Native metadata."
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "Subscription content import failed."
                    } finally {
                        importing = false
                    }
                }
            }) { Text(if (importing) "Validating and importing…" else "Validate and import") }
            }
            }
        }
    }
}

@Composable
private fun NativeSettingsScreen(
    preferences: AppPreferencesRepository,
    onBack: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val routingRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val customDns by preferences.migratedCustomDns.collectAsState(initial = "" to "")
    val reduceMotion by preferences.reduceMotionEnabled.collectAsState(initial = false)
    val textScale by preferences.textScaleFactor.collectAsState(initial = 1f)
    var textScaleDraft by remember(textScale) { mutableStateOf(textScale.coerceIn(0.8f, 1.4f)) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var runtimeStatus by remember { mutableStateOf<String?>(null) }
    var runtimeChecking by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Done") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    Text("Choose how Nexo looks on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ThemePreference.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = theme == option, onClick = { scope.launch { preferences.setTheme(option) } })
                            Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Haptic feedback", style = MaterialTheme.typography.titleMedium)
                            Text("Vibration feedback for supported actions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = hapticsEnabled, onCheckedChange = { enabled -> scope.launch { preferences.setHapticsEnabled(enabled) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Reduce motion", style = MaterialTheme.typography.titleMedium)
                            Text("Minimize non-essential motion effects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = reduceMotion, onCheckedChange = { enabled -> scope.launch { preferences.setReduceMotionEnabled(enabled) } })
                    }
                    Text("Text size · " + (textScaleDraft * 100).toInt() + "%", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = textScaleDraft,
                        onValueChange = { value -> textScaleDraft = (value * 10).toInt() / 10f },
                        onValueChangeFinished = { scope.launch { preferences.setTextScaleFactor(textScaleDraft) } },
                        valueRange = 0.8f..1.4f,
                        steps = 5,
                    )
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Network configuration", style = MaterialTheme.typography.titleLarge)
                    Text("Native VPN preferences saved on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SettingSummaryRow("DNS resolver", when (dnsMode) {
                        "cloudflare" -> "Cloudflare"
                        "google" -> "Google"
                        "quad9" -> "Quad9"
                        "custom" -> "Custom DNS"
                        else -> "Profile default"
                    })
                    SettingSummaryRow("Custom DNS", if (customDns.first.isBlank()) "Not configured" else "Configured")
                    SettingSummaryRow("Custom routing rules", (routingRules?.lineSequence()?.count { it.isNotBlank() } ?: 0).toString() + " rules")
                    SettingSummaryRow("Excluded apps", blockedApps.size.toString() + " apps")
                    Text(
                        "DNS, routing and split-tunnel preferences are saved for Native sessions. Changes apply when the next VPN session starts; real-device behavior still needs acceptance testing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(modifier = Modifier.fillMaxWidth(), onClick = onOpenNetworkSettings) { Text("DNS, routing & split tunnelling") }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Diagnostics", style = MaterialTheme.typography.titleLarge)
                    Text("Check the packaged Xray executable without starting a VPN session.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !runtimeChecking,
                        onClick = {
                            runtimeChecking = true
                            runtimeStatus = null
                            scope.launch {
                                try {
                                    val info = withContext(Dispatchers.IO) {
                                        val privateDir = java.io.File(context.noBackupFilesDir, "native_xray_probe").apply {
                                            if (!exists()) check(mkdirs()) { "Could not create private runtime probe directory." }
                                        }
                                        NativeXrayRuntimeProbe(java.io.File(context.applicationInfo.nativeLibraryDir), privateDir).inspect()
                                    }
                                    runtimeStatus = "Xray runtime: " + info.version + ". VPN was not started."
                                } catch (failure: Exception) {
                                    runtimeStatus = failure.message ?: "Native runtime probe failed."
                                } finally { runtimeChecking = false }
                            }
                        },
                    ) { Text(if (runtimeChecking) "Checking…" else "Check Xray runtime") }
                    runtimeStatus?.let {
                        Text(it, color = if (it.contains("failed", true) || it.contains("unavailable", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("About", style = MaterialTheme.typography.titleLarge)
                    Text("Version, Android compatibility and Native readiness information.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenAbout) { Text("About Nexo") }
                }
            }
        }
    }
}

@Composable
private fun SettingSummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NexoNativeTheme(
    preference: ThemePreference,
    textScale: Float,
    content: @Composable () -> Unit,
) {
    val dark = when (preference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val currentDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale * textScale.coerceIn(0.8f, 1.4f),
        ),
    ) {
        val scheme = if (dark) {
            darkColorScheme(
                primary = Color(0xFF9DBBFF),
                onPrimary = Color(0xFF062E69),
                primaryContainer = Color(0xFF174A9A),
                onPrimaryContainer = Color(0xFFDCE7FF),
                secondary = Color(0xFFB8C7E8),
                background = Color(0xFF0B111B),
                surface = Color(0xFF111A27),
                surfaceVariant = Color(0xFF253247),
                onSurface = Color(0xFFE7ECF5),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF245EDB),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFDCE7FF),
                onPrimaryContainer = Color(0xFF102F70),
                secondary = Color(0xFF526887),
                background = Color(0xFFF4F7FC),
                surface = Color(0xFFFFFFFF),
                surfaceVariant = Color(0xFFE8EEF8),
                onSurface = Color(0xFF182337),
            )
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
private fun NativeProfileImportScreen(
    importer: NativeProfileImporter,
    initialLink: String,
    onBack: () -> Unit,
) {
    var link by remember { mutableStateOf(initialLink) }
    LaunchedEffect(initialLink) { if (initialLink.isNotBlank()) link = initialLink }
    var displayName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var loadingFile by remember { mutableStateOf(false) }
    var loadingClipboard by remember { mutableStateOf(false) }
    var scanningQr by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val openProfileDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                loadingFile = true
                try {
                    val importedText = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = WipingByteArrayOutputStream()
                            try {
                                val buffer = ByteArray(4096)
                                try {
                                    var total = 0
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        require(total <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                                            "Selected profile payload is too large (maximum 1 MB)."
                                        }
                                        output.write(buffer, 0, count)
                                    }
                                } finally {
                                    buffer.fill(0)
                                }
                                output.toByteArray()
                            } finally {
                                output.wipe()
                            }
                        } ?: error("Could not read selected file.")
                        try {
                            decodeUtf8Strict(bytes, "Selected profile file is not valid UTF-8.").trim()
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(importedText) }
                    link = importedText
                    error = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not load profile link from file."
                } finally {
                    loadingFile = false
                }
            }
        } else {
            loadingFile = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Import profile", style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = onBack) { Text("Done") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Paste a supported VLESS, VMess, Trojan, Shadowsocks or SOCKS share link, or raw Xray JSON config. Unsupported formats/options are rejected. The payload is validated and encrypted before Native metadata is saved; import does not connect or change the active VPN.", style = MaterialTheme.typography.bodyMedium)
            TextField(value = displayName, onValueChange = { displayName = it.take(120) }, label = { Text("Profile name (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr)
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = { openProfileDocument.launch(arrayOf("text/*", "application/octet-stream")) }) { Text(if (loadingFile) "Loading profile file…" else "Open profile link or Xray JSON file") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = {
                scanningQr = true
                try {
                    val options = GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                        .enableAutoZoom()
                        .build()
                    GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { barcode ->
                            val scannedText = barcode.rawValue?.trim().orEmpty()
                            if (scannedText.isBlank()) {
                                error = "QR code did not contain any text."
                                scanningQr = false
                            } else {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.Default) {
                                            NativeProfilePayloadParser.parse(scannedText)
                                        }
                                        link = scannedText
                                        error = null
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "QR code does not contain a supported profile."
                                    } finally {
                                        scanningQr = false
                                    }
                                }
                            }
                        }
                        .addOnCanceledListener { scanningQr = false }
                        .addOnFailureListener {
                            scanningQr = false
                            error = "QR scanner is unavailable. Check Google Play services, or use clipboard/file import instead."
                        }
                } catch (_: Exception) {
                    scanningQr = false
                    error = "QR scanner could not be started. Use clipboard or file import instead."
                }
            }) { Text(if (scanningQr) "Opening QR scanner…" else "Scan profile QR code") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = {
                val clipboardText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipboardText.isBlank()) {
                    error = "Clipboard is empty."
                } else {
                    loadingClipboard = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(clipboardText) }
                            link = clipboardText
                            error = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Clipboard does not contain a supported profile."
                        } finally {
                            loadingClipboard = false
                        }
                    }
                }
            }) { Text(if (loadingClipboard) "Checking clipboard…" else "Paste from clipboard") }
            TextField(value = link, onValueChange = { link = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null }, label = { Text("Profile link or Xray JSON config") }, modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr && link.isNotBlank(), onClick = {
                val payloadToImport = link
                val nameToImport = displayName
                importing = true
                error = null
                scope.launch {
                    try {
                        withContext(Dispatchers.Default) { importer.importPayload(payloadToImport, nameToImport) }
                        onBack()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "Import failed. Please verify the link."
                    } finally {
                        importing = false
                    }
                }
            }) { Text(if (importing) "Importing…" else "Encrypt and import") }
            }
            }
        }
    }
}

private fun decodeUtf8Strict(bytes: ByteArray, errorMessage: String): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (failure: Exception) {
    throw IllegalArgumentException(errorMessage, failure)
}


/** Erases the temporary file-import buffer that may contain profile credentials. */
private class WipingByteArrayOutputStream : java.io.ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}
