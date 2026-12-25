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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.nexo.nativeapp.ui.theme.NexoNativeTheme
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
