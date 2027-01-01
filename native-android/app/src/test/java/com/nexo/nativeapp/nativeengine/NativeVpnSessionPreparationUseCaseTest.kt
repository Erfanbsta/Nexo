package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.NativeNetworkPreferences
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class NativeVpnSessionPreparationUseCaseTest {
    @Test
    fun noSelectedProfileStopsBeforeProfileResolutionOrEngineValidation() = runTest {
        val useCase = useCase(selected = flowOf(null), exclusions = flowOf(listOf("com.example.chat")))
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.NoProfileSelected, useCase.prepare())
    }

    @Test
    fun proxyOnlyPreferencesAreCapturedInThePreparedSession() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
            proxySettings = flowOf(true to 17890),
        )
        val result = useCase.prepare()
        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        assertEquals(true, result.proxyOnlyMode)
        assertEquals(17890, result.proxyPort)
    }

    @Test
    fun malformedPersistedSplitTunnelPolicyFailsBeforeProfileResolution() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(listOf("not a package name")),
        )
        assertEquals(
            NativeVpnSessionPreparationUseCase.Outcome.InvalidSplitTunnelPolicy,
            useCase.prepare(),
        )
    }

    @Test
    fun splitTunnelPreferenceReadFailureStopsPreparation() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flow { throw IOException("DataStore unavailable") },
        )
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.PreferenceReadFailed, useCase.prepare())
    }

    @Test
    fun cancellationWhileReadingPreferencesIsPropagated() = runTest {
        val useCase = useCase(
            selected = flow { throw kotlinx.coroutines.CancellationException("cancelled") },
            exclusions = flowOf(emptyList()),
        )
        try {
            useCase.prepare()
            throw AssertionError("Cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Expected: cancellation must never be converted into a connection error.
        }
    }

    @Test
    fun savedDnsResolverIsAppliedToThePreparedNativeSessionConfig() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
            networkPreferences = flowOf(NativeNetworkPreferences("cloudflare", null, null, null)),
        )

        val result = useCase.prepare()

        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        val dns = org.json.JSONObject(result.sessionConfig.json).getJSONObject("dns")
        assertEquals(
            "https://1.1.1.1/dns-query",
            dns.getJSONArray("servers").getString(0),
        )
    }

    @Test
    fun invalidPersistedDnsModeFailsBeforeProfileResolution() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            networkPreferences = flowOf(NativeNetworkPreferences("unknown", null, null, null)),
        )
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.InvalidDnsPolicy, useCase.prepare())
    }

    @Test
    fun savedCustomRoutingRuleIsAppliedToThePreparedSessionConfig() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
            networkPreferences = flowOf(
                NativeNetworkPreferences(
                    dnsMode = "profile",
                    customDnsEndpoint = null,
                    customDnsBootstrap = null,
                    routingRules = "domain:example.com => direct",
                ),
            ),
        )

        val result = useCase.prepare()

        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        val config = org.json.JSONObject(result.sessionConfig.json)
        val rule = config.getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(1)
        assertEquals("domain:example.com", rule.getJSONArray("domain").getString(0))
        assertEquals("freedom", config.getJSONArray("outbounds").let { outbounds ->
            (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
                .first { it.optString("tag") == rule.getString("outboundTag") }
                .getString("protocol")
        })
    }

    @Test
    fun invalidSavedCustomRoutingRuleFailsBeforeProfileResolution() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            networkPreferences = flowOf(
                NativeNetworkPreferences("profile", null, null, "domain:example.com => bypass"),
            ),
        )
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.InvalidRoutingPolicy, useCase.prepare())
    }

    @Test
    fun unreadableEncryptedRoutingPreferencesFailClosedBeforeProfileResolution() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            networkPreferences = flowOf(
                NativeNetworkPreferences(
                    dnsMode = "profile",
                    customDnsEndpoint = null,
                    customDnsBootstrap = null,
                    routingRules = null,
                    routingRulesUnreadable = true,
                ),
            ),
        )
        assertEquals(NativeVpnSessionPreparationUseCase.Outcome.InvalidRoutingPolicy, useCase.prepare())
    }

    @Test
    fun hysteria2ProfilePreparesAValidatedRuntimeConfig() = runTest {
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(emptyList()),
            profilePayload = "hysteria2://test-password@server.example:8080?sni=front.example",
        )
        val result = useCase.prepare()
        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        val outbound = org.json.JSONObject(result.sessionConfig.json)
            .getJSONArray("outbounds")
            .let { entries -> (0 until entries.length()).map { entries.getJSONObject(it) } }
            .first { it.optString("tag") == "proxy" }
        assertEquals("hysteria", outbound.getString("protocol"))
        assertEquals("front.example", outbound.getJSONObject("streamSettings")
            .getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun perAppProxyAllowListPassesOnlySelectedAppsToVpnBuilderSnapshot() = runTest {
        val selectedApps = listOf("com.example.browser", "org.example.chat")
        val result = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(selectedApps),
            perAppEnabled = flowOf(true),
            bypassSelectedApps = flowOf(false),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
        ).prepare()
        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        assertEquals(selectedApps, result.allowedApplications)
        assertTrue(result.disallowedApplications.isEmpty())
    }

    @Test
    fun perAppBypassModePassesSelectedAppsAsVpnExclusions() = runTest {
        val selectedApps = listOf("com.example.browser")
        val result = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(selectedApps),
            perAppEnabled = flowOf(true),
            bypassSelectedApps = flowOf(true),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
        ).prepare()
        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        assertEquals(selectedApps, result.disallowedApplications)
        assertTrue(result.allowedApplications.isEmpty())
    }

    @Test
    fun successfulPreparationReturnsValidatedConfigAndExactSplitTunnelSnapshot() = runTest {
        val exclusions = listOf("com.example.chat", "org.example.browser")
        val useCase = useCase(
            selected = flowOf("profile-1"),
            exclusions = flowOf(exclusions),
            profilePayload = "vless://123e4567-e89b-12d3-a456-426614174000@server.example:443?type=tcp",
        )

        val result = useCase.prepare(mtu = 1400)

        assertTrue(result is NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime)
        result as NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime
        assertEquals(exclusions, result.disallowedApplications)
        assertEquals(1400, result.sessionConfig.mtu)
        assertTrue(result.sessionConfig.json.contains("server.example"))
    }

    private fun useCase(
        selected: Flow<String?>,
        exclusions: Flow<List<String>>,
        profilePayload: String? = null,
        networkPreferences: Flow<NativeNetworkPreferences> = flowOf(NativeNetworkPreferences(null, null, null, null)),
        perAppEnabled: Flow<Boolean> = flowOf(false),
        bypassSelectedApps: Flow<Boolean> = flowOf(true),
        proxySettings: Flow<Pair<Boolean, Int>> = flowOf(false to 10808),
    ): NativeVpnSessionPreparationUseCase {
        val root = createTempDirectory(prefix = "nexo-native-session-preparation").toFile()
        val assetDir = File(root, "assets")
        val assets = NativeXrayAssetInstaller(
            assetDir,
            NativeXrayAssetInstaller.AssetSource { name ->
                ByteArrayInputStream(
                    when (name) {
                        NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                        NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                        else -> throw IOException("Unexpected asset name")
                    },
                )
            },
            NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
        )
        val repository = object : ProfileRepository {
            private val profile = profilePayload?.let { ProfileReference("profile-1", "Test", it, 0) }
            override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(listOfNotNull(profile))
            override suspend fun save(profile: ProfileReference) = Unit
            override suspend fun remove(id: String) = Unit
            override suspend fun clear() = Unit
            override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
            override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
            override suspend fun existingProfileIds(): Set<String> = profile?.let { setOf(it.id) } ?: emptySet()
            override suspend fun findById(id: String): ProfileReference? =
                profile?.takeIf { it.id == id }
                    ?: throw AssertionError("Unexpected profile lookup for preference early-exit test")
        }
        val cipher = object : ProfilePayloadCipher {
            override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
            override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
        }
        return NativeVpnSessionPreparationUseCase(
            selectedProfileId = selected,
            blockedApplications = exclusions,
            resolver = NativeProfileConfigResolver(repository, cipher),
            xrayConfigPreparer = NativeXraySessionConfigPreparer(
                assembler = NativeXrayConfigAssembler(),
                libXray = NativeLibXrayApi {
                    """{"success":true,"data":{},"error":""}"""
                },
                assetInstaller = assets,
            ),
            networkPreferences = networkPreferences,
            perAppProxyEnabled = perAppEnabled,
            bypassSelectedApps = bypassSelectedApps,
            proxySettings = proxySettings,
        )
    }
}
