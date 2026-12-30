package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.popupBlur
import com.nexo.nativeapp.ui.components.NexoMotion
import com.nexo.nativeapp.ui.components.screenInsetsPadding
import com.nexo.nativeapp.ui.components.backdropSource
import com.nexo.nativeapp.ui.components.ScreenInsets
import com.nexo.nativeapp.ui.components.LocalScreenInsets
import com.nexo.nativeapp.ui.components.BackdropBlur
import com.nexo.nativeapp.ui.components.LocalLiteEffects
import com.nexo.nativeapp.ui.components.prefersLiteEffects
import androidx.activity.BackEventCompat
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NamedNavArgument
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.currentBackStackEntryAsState
import com.nexo.nativeapp.ui.components.NexoBottomBar
import com.nexo.nativeapp.ui.components.NexoMessageHost
import com.nexo.nativeapp.ui.components.LocalReduceMotion
import androidx.compose.foundation.layout.padding
import com.nexo.nativeapp.ui.components.nexoBackgroundBrush
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.ui.theme.NexoNativeTheme
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeProfileEditor
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeProfileExporter
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.migration.NativeProfileShareIntentParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as NexoNativeApplication).container }
    private var pendingSharedProfileLink by mutableStateOf<String?>(null)
    private var nativeNavController: androidx.navigation.NavHostController? = null

    override fun onDestroy() {
        // The VPN session is process-scoped and intentionally survives this Activity.
        // Only release a consent request whose result can no longer arrive.
        if (!isChangingConfigurations) container.connectionController.consentResult(false)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSharedProfileLink = runCatching { NativeProfileShareIntentParser.extract(intent) }.getOrNull()
        pendingSharedProfileLink?.let { nativeNavController?.navigate("import-profile") { launchSingleTop = true } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only a fresh launch consumes the intent; rotation must not reopen the import screen.
        if (savedInstanceState == null) {
            pendingSharedProfileLink = runCatching { NativeProfileShareIntentParser.extract(intent) }.getOrNull()
        }
        setContent {
            val theme by container.preferencesRepository.theme.collectAsState(initial = ThemePreference.SYSTEM)
            val textScale by container.preferencesRepository.textScaleFactor.collectAsState(initial = 1f)
            val reduceMotion by container.preferencesRepository.reduceMotionEnabled.collectAsState(initial = false)
            val systemAnimationsDisabled = remember {
                runCatching {
                    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
                        Settings.Global.getFloat(contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
                }.getOrDefault(false)
            }
            val motionReduced = reduceMotion || systemAnimationsDisabled
            NexoNativeTheme(theme, textScale) {
              val liteEffects = remember { prefersLiteEffects(this@MainActivity) }
              CompositionLocalProvider(
                  LocalReduceMotion provides motionReduced,
                  LocalLiteEffects provides liteEffects,
              ) {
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
                                    "An earlier data migration did not finish. Your original data has not been changed."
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
                var pendingNotificationPermission by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
                val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    pendingNotificationPermission?.complete(granted)
                    pendingNotificationPermission = null
                }
                val requestNotificationPermission: suspend () -> Unit = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        val deferred = CompletableDeferred<Boolean>()
                        pendingNotificationPermission = deferred
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        deferred.await()
                    }
                }
                val connection = container.connectionController
                val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    connection.consentResult(result.resultCode == android.app.Activity.RESULT_OK)
                }
                val consentRequest by connection.consentRequest.collectAsState()
                LaunchedEffect(consentRequest) {
                    consentRequest?.let {
                        connection.consentLaunched()
                        consentLauncher.launch(it)
                    }
                }
                val route = navController.currentBackStackEntryAsState().value?.destination?.route
                val backdrop = rememberGraphicsLayer()
                val density = LocalDensity.current
                val statusBar by rememberUpdatedState(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                val navigationBar by rememberUpdatedState(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                var bottomBarHeight by remember { mutableStateOf(navigationBar + 84.dp) }
                var tabBarScrolling by remember { mutableStateOf(false) }
                LaunchedEffect(route) { if (route !in TAB_ROUTES) tabBarScrolling = false }
                // Each destination gets an opaque background (so sliding screens do not show
                // through each other) and the insets that apply to it.
                fun NavGraphBuilder.screen(
                    route: String,
                    arguments: List<NamedNavArgument> = emptyList(),
                    content: @Composable (NavBackStackEntry) -> Unit,
                ) = composable(route, arguments) { entry ->
                    val bottom = if (route in TAB_ROUTES) bottomBarHeight else navigationBar
                    CompositionLocalProvider(LocalScreenInsets provides ScreenInsets(statusBar, bottom)) {
                        Box(Modifier.fillMaxSize().background(nexoBackgroundBrush())) { content(entry) }
                    }
                }
                fun isTabSwitch(from: NavBackStackEntry, to: NavBackStackEntry) =
                    from.destination.route in TAB_ROUTES && to.destination.route in TAB_ROUTES
                Surface(
                    Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) {
                Box(Modifier.fillMaxSize().popupBlur().background(nexoBackgroundBrush())) {
                    val deleteProfiles: suspend (List<String>) -> Unit = { ids ->
                        withContext(NonCancellable) {
                            ids.forEach { container.profileRepository.remove(it) }
                            if (container.preferencesRepository.selectedProfileId.first() in ids) {
                                container.preferencesRepository.selectNativeProfile(null)
                            }
                        }
                    }
                    // Links only, one per line, so the shared text can be imported again.
                    val exportProfiles: suspend (List<String>) -> List<String> = { ids ->
                        withContext(Dispatchers.IO) {
                            val exporter = NativeProfileExporter(container.profileRepository, container.profileSecretStore)
                            ids.mapNotNull { id ->
                                try {
                                    exporter.exportShareLink(id)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                    }
                    NavHost(
                        navController,
                        // A shared profile link must still have Home underneath for Back.
                        startDestination = "home",
                        // Recording the screen is only needed when something blurs it.
                        modifier = Modifier.fillMaxSize().then(if (liteEffects) Modifier else Modifier.backdropSource(backdrop)),
                        // Push: the new page enters from the right while the previous page
                        // shifts just enough to remain visible underneath. Pop reverses the motion.
                        enterTransition = {
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabEnter(motionReduced)
                            else NexoMotion.enter(true, motionReduced)
                        },
                        exitTransition = {
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabExit(motionReduced)
                            else NexoMotion.exit(true, motionReduced, 0.24f)
                        },
                        popEnterTransition = {
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabEnter(motionReduced)
                            else NexoMotion.enter(false, motionReduced, 0.42f)
                        },
                        popExitTransition = {
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabExit(motionReduced)
                            else NexoMotion.exit(false, motionReduced)
                        },
                        // Navigation 2.10.2 has separate transitions for predictive system Back.
                        // Match the direction of the edge gesture so the previous page follows it.
                        predictivePopEnterTransition = { swipeEdge ->
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabEnter(motionReduced)
                            else NexoMotion.enter(
                                forward = swipeEdge == BackEventCompat.EDGE_RIGHT,
                                reduced = motionReduced,
                                distance = 0.42f,
                            )
                        },
                        predictivePopExitTransition = { swipeEdge ->
                            if (isTabSwitch(initialState, targetState)) NexoMotion.tabExit(motionReduced)
                            else NexoMotion.exit(
                                forward = swipeEdge == BackEventCompat.EDGE_RIGHT,
                                reduced = motionReduced,
                            )
                        },
                    ) {
                        screen("home") {
                            HomeScreen(
                                profiles = container.profileRepository.observeProfiles(),
                                selectedProfileId = container.preferencesRepository.selectedProfileId,
                                sources = container.subscriptionSources.sources,
                                sourceLinks = container.subscriptionSources.links,
                                cipher = container.profileSecretStore,
                                pingSession = container.pingSession,
                                serverSort = container.preferencesRepository.serverSort,
                                hapticsEnabled = container.preferencesRepository.hapticsEnabled,
                                reduceMotionEnabled = container.preferencesRepository.reduceMotionEnabled,
                                forceReduceMotion = systemAnimationsDisabled,
                                onTabBarScrollingChanged = { tabBarScrolling = it },
                                connection = connection,
                                requestNotificationPermission = requestNotificationPermission,
                                importer = NativeProfileImporter(container.profileRepository, container.profileSecretStore),
                                subscriptionImporter = NativeSubscriptionImporter(container.profileRepository, container.profileSecretStore),
                                subscriptionSources = container.subscriptionSources,
                                subscriptionUserAgent = container.preferencesRepository.migratedSubscriptionUserAgent,
                                migrationRecoveryMessage = migrationRecoveryMessage,
                                onSelectProfile = { id -> container.preferencesRepository.selectNativeProfile(id) },
                                onImportManually = { navController.navigate("new-config") },
                                onEditProfile = { id -> navController.navigate("edit-profile/$id") },
                                onExportProfiles = exportProfiles,
                                onDeleteProfiles = deleteProfiles,
                            )
                            LaunchedEffect(Unit) {
                                if (pendingSharedProfileLink != null) navController.navigate("import-profile")
                            }
                        }
                        screen("profiles") {
                            NativeProfilesScreen(
                                profiles = container.profileRepository.observeProfiles(),
                                selectedProfileId = container.preferencesRepository.selectedProfileId,
                                cipher = container.profileSecretStore,
                                onSelectProfile = { id ->
                                    require(container.profileRepository.findById(id) != null) { "Profile was not found." }
                                    container.preferencesRepository.selectNativeProfile(id)
                                },
                                onImportProfile = { navController.navigate("import-profile") },
                                onImportLegacySnapshot = { navController.navigate("legacy-migration") },
                                onEditProfile = { id -> navController.navigate("edit-profile/$id") },
                                onMoveProfile = { id, direction -> container.profileRepository.move(id, direction) },
                                onDeleteProfiles = deleteProfiles,
                                onExportProfiles = exportProfiles,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        screen("new-config") {
                            NativeNewConfigScreen(
                                importer = NativeProfileImporter(container.profileRepository, container.profileSecretStore),
                                onBack = { navController.popBackStack() },
                            )
                        }
                        screen("import-profile") {
                            val initialLink = pendingSharedProfileLink.orEmpty()
                            LaunchedEffect(initialLink) {
                                if (initialLink.isNotBlank()) pendingSharedProfileLink = null
                            }
                            NativeProfileImportScreen(
                                importer = NativeProfileImporter(container.profileRepository, container.profileSecretStore),
                                subscriptionImporter = NativeSubscriptionImporter(container.profileRepository, container.profileSecretStore),
                                initialLink = initialLink,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        screen("edit-profile/{profileId}") { entry ->
                            val profileId = entry.arguments?.getString("profileId") ?: error("Profile ID is missing.")
                            val profileList by container.profileRepository.observeProfiles().collectAsState(initial = emptyList())
                            val current = profileList.firstOrNull { it.id == profileId }
                            // Keep the last row while deleting, so the editor can finish and navigate back.
                            val lastSeen = remember { arrayOfNulls<ProfileReference>(1) }
                            if (current != null) lastSeen[0] = current
                            val profile = current ?: lastSeen[0]
                            if (profile == null) {
                                Text("Loading config…", Modifier.screenInsetsPadding())
                            } else {
                                val plaintext = remember(profile.secretKey) {
                                  runCatching {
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
                                }
                                if (plaintext == null) {
                                    Text("Stored config could not be decoded safely; editing is disabled.", Modifier.screenInsetsPadding())
                                } else {
                                    val editor = NativeProfileEditor(container.profileRepository, container.profileSecretStore)
                                    NativeProfileEditScreen(
                                        profileName = profile.displayName,
                                        groupName = profile.groupName,
                                        initialPayload = plaintext,
                                        onSavePayload = { payload, name ->
                                            withContext(Dispatchers.Default) { editor.updatePayload(profileId, payload, name) }
                                        },
                                        onSetGroup = { group ->
                                            withContext(Dispatchers.Default) { editor.updateGroup(profileId, group) }
                                        },
                                        onTest = { container.nativeProfileConfigValidation.validate(profileId).toUserMessage() },
                                        onExport = {
                                            withContext(Dispatchers.Default) {
                                                NativeProfileExporter(container.profileRepository, container.profileSecretStore)
                                                    .exportShareLink(profileId)
                                            }
                                        },
                                        onDuplicate = {
                                            withContext(Dispatchers.Default) {
                                                NativeProfileImporter(container.profileRepository, container.profileSecretStore)
                                                    .duplicateProfile(profileId)
                                            }
                                        },
                                        onDelete = {
                                            withContext(NonCancellable) {
                                                container.profileRepository.remove(profileId)
                                                if (container.preferencesRepository.selectedProfileId.first() == profileId) {
                                                    container.preferencesRepository.selectNativeProfile(null)
                                                }
                                            }
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }
                            }
                        }
                        screen("legacy-migration") {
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
                        screen("settings") {
                            NativeSettingsScreen(
                                preferences = container.preferencesRepository,
                                geoDataUpdater = container.nativeGeoDataUpdater,
                                forceReduceMotion = systemAnimationsDisabled,
                                onTabBarScrollingChanged = { tabBarScrolling = it },
                                onOpenNetworkSection = { navController.navigate("network-settings?section=$it") },
                                onOpenLogs = { navController.navigate("logs") },
                                onOpenAbout = { navController.navigate("about") },
                            )
                        }
                        screen(
                            "network-settings?section={section}",
                            arguments = listOf(navArgument("section") { nullable = true }),
                        ) { entry ->
                            NativeNetworkSettingsScreen(
                                preferences = container.preferencesRepository,
                                onBack = { navController.popBackStack() },
                                section = entry.arguments?.getString("section") ?: "dns",
                            )
                        }
                        screen("logs") {
                            NativeLogsScreen(onBack = { navController.popBackStack() })
                        }
                        screen("about") {
                            NativeAboutScreen(onBack = { navController.popBackStack() }, reduceMotion = motionReduced)
                        }
                    }
                    BackdropBlur(backdrop, atTop = true, Modifier.fillMaxWidth().height(statusBar + 18.dp))
                    AnimatedVisibility(
                        visible = route in TAB_ROUTES && !tabBarScrolling,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = if (motionReduced) EnterTransition.None
                        else fadeIn(tween(170, easing = NexoMotion.Easing)) + slideInVertically(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)) { it },
                        exit = if (motionReduced) ExitTransition.None
                        else fadeOut(tween(130, easing = NexoMotion.Easing)) + slideOutVertically(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)) { it },
                    ) {
                        Box(Modifier.onSizeChanged { bottomBarHeight = with(density) { it.height.toDp() } }) {
                            BackdropBlur(backdrop, atTop = false, Modifier.matchParentSize())
                            NexoBottomBar(
                                homeSelected = route != "settings",
                                onHome = { navController.popBackStack("home", inclusive = false) },
                                onSettings = {
                                    navController.navigate("settings") {
                                        popUpTo("home")
                                        launchSingleTop = true
                                    }
                                },
                                reduceMotion = motionReduced,
                            )
                        }
                    }
                    NexoMessageHost(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomBarHeight + 8.dp))
                }
                }
              }
            }
        }
    }

    private companion object {
        val TAB_ROUTES = setOf("home", "settings")
    }
}
