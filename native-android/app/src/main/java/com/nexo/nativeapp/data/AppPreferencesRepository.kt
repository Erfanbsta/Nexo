package com.nexo.nativeapp.data
import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexo.nativeapp.migration.LegacyProfileSnapshotCodec
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.security.ProfileSecretStore
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
private val Context.nexoPreferences by preferencesDataStore(name = "nexo_native_preferences")
enum class ThemePreference { SYSTEM, LIGHT, DARK }

data class NativeNetworkPreferences(
    val dnsMode: String?,
    val customDnsEndpoint: String?,
    val customDnsBootstrap: String?,
    val routingRules: String?,
    val routingRulesUnreadable: Boolean = false,
)
class AppPreferencesRepository(
    private val context: Context,
    private val cipher: ProfilePayloadCipher = ProfileSecretStore(),
) {
    private val themeKey = stringPreferencesKey("theme_preference")
    private val hapticsKey = booleanPreferencesKey("haptics_enabled")
    private val selectedProfileKey = stringPreferencesKey("selected_native_profile_id")
    private val blockedApplicationsKey = stringSetPreferencesKey("native_blocked_applications")
    private val legacyDnsModeKey = stringPreferencesKey("legacy_dns_mode")
    private val legacyRoutingRulesKey = stringPreferencesKey("legacy_routing_rules")
    private val legacySubscriptionUserAgentKey = stringPreferencesKey("legacy_subscription_user_agent")
    private val legacyCustomDnsEndpointKey = stringPreferencesKey("legacy_custom_dns_endpoint")
    private val legacyCustomDnsBootstrapKey = stringPreferencesKey("legacy_custom_dns_bootstrap")
    private val legacyEngineOptionsJsonKey = stringPreferencesKey("legacy_engine_options_json")
    private val reduceMotionKey = booleanPreferencesKey("reduce_motion_enabled")
    private val notificationProfileDetailsKey = booleanPreferencesKey("notification_profile_details_enabled")
    private val serverSortKey = stringPreferencesKey("server_sort")
    private val notificationTrafficSpeedKey = booleanPreferencesKey("notification_traffic_speed_enabled")
    private val textScaleKey = floatPreferencesKey("text_scale_factor")
    private val pendingLegacyMigrationKey = stringPreferencesKey("pending_legacy_migration_journal")
    /** Native metadata selection only; this does not start or change the active VPN tunnel. */
    val selectedProfileId: Flow<String?> = context.nexoPreferences.data.map { it[selectedProfileKey] }
    val theme: Flow<ThemePreference> = context.nexoPreferences.data.map { values ->
        runCatching { ThemePreference.valueOf(values[themeKey] ?: ThemePreference.SYSTEM.name) }
            .getOrDefault(ThemePreference.SYSTEM)
    }
    val hapticsEnabled: Flow<Boolean> = context.nexoPreferences.data.map { it[hapticsKey] ?: true }
    /** Apps excluded from the VPN; these are the Native equivalent of legacy blockedApps. */
    val blockedApplications: Flow<List<String>> = context.nexoPreferences.data.map { values ->
        values[blockedApplicationsKey].orEmpty().sorted()
    }
    val migratedDnsMode: Flow<String?> = context.nexoPreferences.data.map { it[legacyDnsModeKey] }
    /** One DataStore snapshot for Native network preparation; sensitive fields are decrypted in memory. */
    val nativeNetworkPreferences: Flow<NativeNetworkPreferences> = context.nexoPreferences.data.map { values ->
        val encryptedRules = values[legacyRoutingRulesKey]
        val decryptedRules = decryptSetting(encryptedRules)
        NativeNetworkPreferences(
            dnsMode = values[legacyDnsModeKey],
            customDnsEndpoint = decryptSetting(values[legacyCustomDnsEndpointKey]),
            customDnsBootstrap = values[legacyCustomDnsBootstrapKey],
            routingRules = decryptedRules,
            routingRulesUnreadable = encryptedRules != null && decryptedRules == null,
        )
    }
    val migratedRoutingRules: Flow<String?> = context.nexoPreferences.data.map {
        decryptSetting(it[legacyRoutingRulesKey])
    }
    val migratedSubscriptionUserAgent: Flow<String?> = context.nexoPreferences.data.map {
        decryptSetting(it[legacySubscriptionUserAgentKey])
    }
    val migratedCustomDns: Flow<Pair<String, String>> = context.nexoPreferences.data.map { values ->
        (decryptSetting(values[legacyCustomDnsEndpointKey]).orEmpty() to
            values[legacyCustomDnsBootstrapKey].orEmpty())
    }
    /** Retained verbatim for a reviewed future Native engine-options mapping; never blindly applied to Xray. */
    val legacyEngineOptionsJson: Flow<String?> = context.nexoPreferences.data.map {
        decryptSetting(it[legacyEngineOptionsJsonKey])
    }
    val reduceMotionEnabled: Flow<Boolean> = context.nexoPreferences.data.map { it[reduceMotionKey] ?: true }
    val notificationProfileDetailsEnabled: Flow<Boolean> = context.nexoPreferences.data.map { it[notificationProfileDetailsKey] ?: true }
    val notificationTrafficSpeedEnabled: Flow<Boolean> = context.nexoPreferences.data.map { it[notificationTrafficSpeedKey] ?: true }
    val serverSort: Flow<String?> = context.nexoPreferences.data.map { it[serverSortKey] }
    val textScaleFactor: Flow<Float> = context.nexoPreferences.data.map { it[textScaleKey] ?: 1f }
    private suspend fun editPreferences(transform: (MutablePreferences) -> Unit) {
        // Finish a DataStore transaction even if its settings screen leaves composition.
        withContext(NonCancellable) {
            context.nexoPreferences.edit(transform)
        }
    }

    suspend fun setTheme(theme: ThemePreference) {
        editPreferences { it[themeKey] = theme.name }
    }
    suspend fun setHapticsEnabled(enabled: Boolean) {
        editPreferences { it[hapticsKey] = enabled }
    }
    suspend fun setNotificationProfileDetailsEnabled(enabled: Boolean) { editPreferences { it[notificationProfileDetailsKey] = enabled } }
    suspend fun setNotificationTrafficSpeedEnabled(enabled: Boolean) { editPreferences { it[notificationTrafficSpeedKey] = enabled } }
    suspend fun setServerSort(key: String) { editPreferences { it[serverSortKey] = key } }
    suspend fun setReduceMotionEnabled(enabled: Boolean) {
        editPreferences { it[reduceMotionKey] = enabled }
    }
    suspend fun setTextScaleFactor(scale: Float) {
        val validated = validateTextScaleFactor(scale)
        editPreferences { it[textScaleKey] = validated }
    }
    suspend fun setBlockedApplications(packageNames: List<String>) {
        val validated = validateBlockedApplications(packageNames)
        editPreferences { values -> values[blockedApplicationsKey] = validated.toSet() }
    }
    /** Applies the reviewed, portable subset of Flutter preferences in one DataStore transaction. */
    suspend fun applyLegacySettings(settings: LegacyAppSettings) {
        val blocked = validateBlockedApplications(settings.blockedApplications)
        val encryptedRoutingRules = settings.routingRules?.let(::encryptSetting)
        val encryptedUserAgent = settings.subscriptionUserAgent?.let(::encryptSetting)
        val encryptedCustomDnsEndpoint = settings.customDnsEndpoint?.let(::encryptSetting)
        val encryptedEngineOptions = settings.engineOptionsJson?.let(::encryptSetting)
        editPreferences { values ->
            settings.theme?.let { values[themeKey] = it.uppercase() }
            settings.hapticsEnabled?.let { values[hapticsKey] = it }
            settings.reduceMotion?.let { values[reduceMotionKey] = it }
            settings.textScale?.let { values[textScaleKey] = it }
            settings.dnsMode?.let { values[legacyDnsModeKey] = it }
            encryptedRoutingRules?.let { values[legacyRoutingRulesKey] = it }
            values[blockedApplicationsKey] = blocked.toSet()
            encryptedUserAgent?.let { values[legacySubscriptionUserAgentKey] = it }
            encryptedCustomDnsEndpoint?.let { values[legacyCustomDnsEndpointKey] = it }
            settings.customDnsBootstrap?.let { values[legacyCustomDnsBootstrapKey] = it }
            encryptedEngineOptions?.let { values[legacyEngineOptionsJsonKey] = it }
        }
    }

    /** Persist the minimal encrypted journal needed to finish settings/selection after process death. */
    suspend fun savePendingLegacyMigration(pending: PendingLegacyMigration) {
        require(pending.migrationId.isNotBlank() && pending.migrationId.length <= 128 &&
            pending.migrationId.none(Char::isISOControl) &&
            pending.snapshotSha256.matches(Regex("[a-fA-F0-9]{64}")) &&
            pending.migrationId == java.util.UUID.nameUUIDFromBytes(
                pending.snapshotSha256.lowercase().toByteArray(Charsets.UTF_8),
            ).toString() &&
            (pending.selectedProfileId == null ||
                pending.selectedProfileId.length in 1..LegacyProfileMigrationPreflight.MAX_PROFILE_ID_LENGTH &&
                    pending.selectedProfileId.none(Char::isISOControl)) &&
            pending.profileCount in 0..LegacyProfileMigrationPreflight.MAX_PROFILE_COUNT &&
            pending.schemaVersion in LegacyProfileMigrationPreflight.LEGACY_SCHEMA_VERSION..LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION) {
            "Pending migration journal is invalid."
        }
        pending.settings?.let { settings ->
            LegacyProfileMigrationPreflight.prepare(
                LegacyProfileExportSnapshot(
                    LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION,
                    null,
                    emptyList(),
                    settings,
                ),
            )
        }
        val settingsJson = pending.settings?.let(::encodeLegacySettings)
        require(pending.schemaVersion != LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION || settingsJson != null) {
            "Version 2 pending migration journal requires settings."
        }
        val json = JSONObject().apply {
            put("migrationId", pending.migrationId)
            put("snapshotSha256", pending.snapshotSha256.lowercase())
            put("profileCount", pending.profileCount)
            put("selectedProfileId", pending.selectedProfileId ?: JSONObject.NULL)
            put("schemaVersion", pending.schemaVersion)
            put("settings", settingsJson ?: JSONObject.NULL)
        }.toString()
        val plaintext = json.toByteArray(Charsets.UTF_8)
        val encrypted = try {
            cipher.encrypt(plaintext)
        } finally {
            plaintext.fill(0)
        }
        editPreferences { values -> values[pendingLegacyMigrationKey] = encrypted }
    }

    /** Reads and validates the Keystore-encrypted journal without applying it. */
    suspend fun readPendingLegacyMigration(): PendingLegacyMigration? {
        val encrypted = context.nexoPreferences.data.first()[pendingLegacyMigrationKey] ?: return null
        val plaintext = cipher.decrypt(encrypted)
        try {
            val jsonText = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(plaintext))
                .toString()
            val root = JSONObject(jsonText)
            val schemaVersion = root.getInt("schemaVersion")
            val settingsObject = if (root.has("settings") && !root.isNull("settings")) {
                root.getJSONObject("settings")
            } else null
            val settings = settingsObject?.let { raw ->
                val snapshot = JSONObject()
                    .put("schemaVersion", LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION)
                    .put("selectedProfileId", JSONObject.NULL)
                    .put("profiles", JSONArray())
                    .put("settings", raw)
                LegacyProfileSnapshotCodec.decode(snapshot.toString()).settings
            }
            val pending = PendingLegacyMigration(
                migrationId = root.getString("migrationId"),
                snapshotSha256 = root.getString("snapshotSha256"),
                profileCount = root.getInt("profileCount"),
                selectedProfileId = if (root.isNull("selectedProfileId")) null else root.getString("selectedProfileId"),
                settings = settings,
                schemaVersion = schemaVersion,
            )
            require(pending.migrationId.isNotBlank() && pending.migrationId.length <= 128 &&
                pending.migrationId.none(Char::isISOControl) &&
                pending.snapshotSha256.matches(Regex("[a-fA-F0-9]{64}")) &&
                pending.migrationId == java.util.UUID.nameUUIDFromBytes(
                    pending.snapshotSha256.lowercase().toByteArray(Charsets.UTF_8),
                ).toString() &&
                (pending.selectedProfileId == null ||
                    pending.selectedProfileId.length in 1..LegacyProfileMigrationPreflight.MAX_PROFILE_ID_LENGTH &&
                        pending.selectedProfileId.none(Char::isISOControl)) &&
                pending.profileCount in 0..LegacyProfileMigrationPreflight.MAX_PROFILE_COUNT &&
                pending.schemaVersion in LegacyProfileMigrationPreflight.LEGACY_SCHEMA_VERSION..LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION &&
                (pending.schemaVersion != LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION || pending.settings != null)) {
                "Pending migration journal is invalid."
            }
            pending.settings?.let {
                LegacyProfileMigrationPreflight.prepare(
                    LegacyProfileExportSnapshot(
                        LegacyProfileMigrationPreflight.SUPPORTED_SCHEMA_VERSION,
                        null,
                        emptyList(),
                        it,
                    ),
                )
            }
            return pending
        } finally {
            plaintext.fill(0)
        }
    }

    suspend fun clearPendingLegacyMigration() {
        editPreferences { it.remove(pendingLegacyMigrationKey) }
    }

    private fun encodeLegacySettings(settings: LegacyAppSettings): JSONObject =
        JSONObject().apply {
            put("dnsMode", settings.dnsMode ?: JSONObject.NULL)
            put("routingRules", settings.routingRules ?: JSONObject.NULL)
            put("blockedApplications", JSONArray(settings.blockedApplications))
            put("subscriptionUserAgent", settings.subscriptionUserAgent ?: JSONObject.NULL)
            put("customDnsEndpoint", settings.customDnsEndpoint ?: JSONObject.NULL)
            put("customDnsBootstrap", settings.customDnsBootstrap ?: JSONObject.NULL)
            put("engineOptions", settings.engineOptionsJson?.let(::JSONObject) ?: JSONObject.NULL)
            put("theme", settings.theme ?: JSONObject.NULL)
            put("hapticsEnabled", settings.hapticsEnabled ?: JSONObject.NULL)
            put("reduceMotion", settings.reduceMotion ?: JSONObject.NULL)
            put("textScale", settings.textScale?.toDouble() ?: JSONObject.NULL)
        }

    /**
     * Persist editable Native DNS/routing/split-tunnel and subscription settings in one
     * DataStore transaction. Sensitive rule text, Custom DoH endpoint and User-Agent
     * are encrypted at rest. DNS and typed Proxy/Direct/Block routing policies are
     * consumed by Native session preparation; imported profile rules are preserved.
     */
    suspend fun saveNativeNetworkPreferences(
        dnsMode: String?,
        routingRules: String?,
        customDnsEndpoint: String?,
        customDnsBootstrap: String?,
        blockedApplications: List<String>,
        subscriptionUserAgent: String?,
    ) {
        val dns = validateDnsMode(dnsMode)
        val rules = validateRoutingRules(routingRules)
        val endpoint = customDnsEndpoint?.trim()?.takeIf(String::isNotEmpty)
        val bootstrap = customDnsBootstrap?.trim()?.takeIf(String::isNotEmpty)
        validateCustomDns(endpoint, bootstrap, dns == "custom")
        val userAgent = subscriptionUserAgent?.trim()?.takeIf(String::isNotEmpty)?.also {
            require(it.length <= 512 && it.none(Char::isISOControl)) { "Subscription User-Agent is invalid." }
        }
        val blocked = validateBlockedApplications(blockedApplications)
        val encryptedRules = rules?.let(::encryptSetting)
        val encryptedUserAgent = userAgent?.let(::encryptSetting)
        val encryptedEndpoint = endpoint?.let(::encryptSetting)
        editPreferences { values ->
            if (dns == null) values.remove(legacyDnsModeKey) else values[legacyDnsModeKey] = dns
            if (encryptedRules == null) values.remove(legacyRoutingRulesKey) else values[legacyRoutingRulesKey] = encryptedRules
            if (encryptedUserAgent == null) values.remove(legacySubscriptionUserAgentKey) else values[legacySubscriptionUserAgentKey] = encryptedUserAgent
            if (encryptedEndpoint == null) values.remove(legacyCustomDnsEndpointKey) else values[legacyCustomDnsEndpointKey] = encryptedEndpoint
            if (bootstrap == null) values.remove(legacyCustomDnsBootstrapKey) else values[legacyCustomDnsBootstrapKey] = bootstrap
            values[blockedApplicationsKey] = blocked.toSet()
        }
    }

    suspend fun selectNativeProfile(profileId: String?) {
        editPreferences { values ->
            if (profileId.isNullOrBlank()) values.remove(selectedProfileKey)
            else values[selectedProfileKey] = profileId
        }
    }

    private fun encryptSetting(value: String): String {
        val plaintext = value.toByteArray(Charsets.UTF_8)
        return try {
            cipher.encrypt(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun decryptSetting(encoded: String?): String? {
        if (encoded == null) return null
        val plaintext = try {
            cipher.decrypt(encoded)
        } catch (_: Exception) {
            return null
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(plaintext))
                .toString()
        } catch (_: Exception) {
            null
        } finally {
            plaintext.fill(0)
        }
    }

    internal companion object {
        private const val MAX_BLOCKED_APPLICATIONS = 256
        private const val MAX_PACKAGE_NAME_LENGTH = 255
        private const val NEXO_APPLICATION_ID = "com.nexo.nexo_vpn"
        private val PACKAGE_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)+")

        internal fun validateTextScaleFactor(scale: Float): Float {
            require(scale.isFinite() && scale in 0.8f..1.4f) {
                "Text scale must be between 80% and 140%."
            }
            return scale
        }

        internal fun validateDnsMode(dnsMode: String?): String? {
            val mode = dnsMode?.trim()?.takeIf(String::isNotEmpty) ?: return null
            require(mode in setOf("profile", "cloudflare", "google", "quad9", "custom")) {
                "DNS mode is not supported."
            }
            return mode
        }

        internal fun validateCustomDns(endpoint: String?, bootstrap: String?, required: Boolean) {
            if (endpoint == null && bootstrap == null && !required) return
            require(endpoint != null && bootstrap != null) {
                "Custom DNS requires both an HTTPS resolver URL and a bootstrap IP."
            }
            val resolver = requireNotNull(endpoint)
            val ipAddress = requireNotNull(bootstrap)
            require(resolver.length <= 512 && ipAddress.length <= 64) {
                "Custom DNS endpoint or bootstrap exceeds the supported length."
            }
            require(resolver.none(Char::isISOControl) && ipAddress.none(Char::isISOControl)) {
                "Custom DNS endpoint or bootstrap contains invalid control characters."
            }
            val uri = runCatching { java.net.URI(resolver) }.getOrNull()
            require(uri != null && uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() && (uri.port == -1 || uri.port in 1..65535) &&
                uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
                "Custom DNS endpoint must be a valid HTTPS URL without credentials, query, or fragment."
            }
            val validIpv4 = ipAddress.split(".").let { parts ->
                parts.size == 4 && parts.all { part -> part.isNotEmpty() && part.all(Char::isDigit) &&
                    part.toIntOrNull()?.let { it in 0..255 && part == it.toString() } == true }
            }
            val validIpv6 = ipAddress.contains(":") && ipAddress.all { it in "0123456789abcdefABCDEF:." } &&
                runCatching { java.net.InetAddress.getByName(ipAddress).address.size == 16 }.getOrDefault(false)
            require(validIpv4 || validIpv6) { "Custom DNS bootstrap must be a numeric IPv4 or IPv6 address." }
        }

        internal fun validateRoutingRules(routingRules: String?): String? {
            val rules = routingRules?.takeIf(String::isNotBlank) ?: return null
            require(rules.toByteArray(Charsets.UTF_8).size <= 64 * 1024) {
                "Routing rules exceed the 64 KiB limit."
            }
            require(rules.none { it.isISOControl() && it !in listOf('\n', '\r', '\t') }) {
                "Routing rules contain an invalid control character."
            }
            return rules
        }

        fun validateBlockedApplications(packageNames: List<String>): List<String> {
            require(packageNames.size <= MAX_BLOCKED_APPLICATIONS) {
                "Too many split-tunnelling applications were selected."
            }
            require(packageNames.distinct().size == packageNames.size) {
                "Duplicate split-tunnelling applications are not allowed."
            }
            require(packageNames.all { name ->
                name.length in 1..MAX_PACKAGE_NAME_LENGTH &&
                    PACKAGE_NAME.matches(name) && name != NEXO_APPLICATION_ID
            }) {
                "A split-tunnelling package name is invalid or refers to Nexo."
            }
            return packageNames.sorted()
        }
    }
}
