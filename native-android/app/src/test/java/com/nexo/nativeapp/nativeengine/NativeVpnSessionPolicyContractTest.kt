package com.nexo.nativeapp.nativeengine

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NativeVpnSessionPolicyContractTest {
    @Test
    fun preparedAllowListIsRetainedAsASeparateAndroidVpnPolicy() {
        val allowed = listOf("com.example.browser", "org.example.chat")
        val prepared = NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime(
            sessionConfig = NativeXraySessionConfig("{}", 1500),
            disallowedApplications = emptyList(),
            allowedApplications = allowed,
        )
        assertEquals(allowed, prepared.allowedApplications)
        assertTrue(prepared.disallowedApplications.isEmpty())
    }

    @Test
    fun legacyAdapterCannotSilentlyDropNonEmptySplitTunnelPolicy() = runTest {
        val engine = LegacyEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        try {
            coordinator.connect("{}", listOf("com.example.chat"))
            fail("An adapter that cannot apply exclusions must fail closed.")
        } catch (_: IllegalArgumentException) {
            // Expected: the compatibility bridge rejects unsupported policy.
        }

        assertEquals(0, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(
            NativeVpnSessionCoordinator.SessionState.Failed("Native VPN engine operation failed."),
            coordinator.state.value,
        )
    }

    @Test
    fun legacyAdapterRemainsCompatibleWhenThereAreNoExclusions() = runTest {
        val engine = LegacyEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect("{}", emptyList())

        assertEquals(1, engine.starts)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun preparedSessionConnectPassesExactConfigAndExclusionSnapshot() = runTest {
        val config = NativeXraySessionConfig(
            json = "{\"outbounds\":[1]}",
            mtu = 1500,
        )
        val exclusions = listOf("com.example.chat", "com.example.mail")
        val prepared = NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime(
            sessionConfig = config,
            disallowedApplications = exclusions,
        )
        val engine = PolicyAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect(prepared)

        assertEquals(config.json, engine.lastConfig)
        assertEquals(exclusions, engine.lastPolicy)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun changingSelectedAllowListRestartsTheExistingSession() = runTest {
        val first = preparedSession("{}", 1500, emptyList(), listOf("com.example.browser"))
        val replacement = preparedSession("{}", 1500, emptyList(), listOf("org.example.chat"))
        val engine = PreparedAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect(first)
        coordinator.connect(replacement)

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(replacement, engine.lastPrepared)
    }

    @Test
    fun switchingBetweenAllowListAndBypassRestartsTheExistingSession() = runTest {
        val selected = listOf("com.example.browser")
        val first = preparedSession("{}", 1500, emptyList(), selected)
        val replacement = preparedSession("{}", 1500, selected, emptyList())
        val engine = PreparedAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect(first)
        coordinator.connect(replacement)

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(replacement, engine.lastPrepared)
    }

    @Test
    fun switchingBetweenVpnAndProxyOnlyOrChangingProxyPortRestartsTheSession() = runTest {
        val engine = ModeAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)
        val vpn = preparedSession("{}", 1500, emptyList())
        val proxy = vpn.copy(proxyOnlyMode = true, proxyPort = 17890)

        coordinator.connect(vpn)
        coordinator.connect(proxy)

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(proxy, engine.lastPrepared)
    }

    @Test
    fun changedPreparedTunMtuRestartsTheExistingSession() = runTest {
        val first = preparedSession("{}", 1500, listOf("com.example.chat"))
        val replacement = preparedSession("{}", 1400, listOf("com.example.chat"))
        val engine = PreparedAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect(first)
        coordinator.connect(replacement)

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(replacement, engine.lastPrepared)
    }

    @Test
    fun replacementUsesTheNewTypedPreparedSessionSnapshot() = runTest {
        val first = preparedSession("{\"outbounds\":[1]}", 1500, listOf("com.example.chat"))
        val replacement = preparedSession("{\"outbounds\":[2]}", 1400, listOf("com.example.mail"))
        val engine = PreparedAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect(first)
        coordinator.connect(replacement)

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(replacement, engine.lastPrepared)
        assertEquals(NativeVpnSessionCoordinator.SessionState.Connected, coordinator.state.value)
    }

    @Test
    fun reorderedSplitTunnelPolicyKeepsTheExistingSession() = runTest {
        val engine = PolicyAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect("{}", listOf("com.example.chat", "com.example.mail"))
        coordinator.connect("{}", listOf("com.example.mail", "com.example.chat"))

        assertEquals(1, engine.starts)
        assertEquals(0, engine.stops)
        assertEquals(listOf("com.example.chat", "com.example.mail"), engine.lastPolicy)
    }

    @Test
    fun changedSplitTunnelPolicyRestartsTheExistingSession() = runTest {
        val engine = PolicyAwareEngine()
        val coordinator = NativeVpnSessionCoordinator(engine)

        coordinator.connect("{}", listOf("com.example.chat"))
        coordinator.connect("{}", listOf("com.example.mail"))

        assertEquals(2, engine.starts)
        assertEquals(1, engine.stops)
        assertEquals(listOf("com.example.mail"), engine.lastPolicy)
    }

    private fun preparedSession(
        json: String,
        mtu: Int,
        exclusions: List<String>,
        allowed: List<String> = emptyList(),
    ) = NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime(
        sessionConfig = NativeXraySessionConfig(json, mtu),
        disallowedApplications = exclusions,
        allowedApplications = allowed,
    )

    private class ModeAwareEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var lastPrepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime? = null
        override suspend fun start(configJson: String): NativeVpnEngine.StartResult = error("Typed session required.")
        override suspend fun start(configJson: String, disallowedApplications: List<String>): NativeVpnEngine.StartResult = error("Typed session required.")
        override suspend fun start(prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime): NativeVpnEngine.StartResult {
            starts++
            lastPrepared = prepared
            return if (prepared.proxyOnlyMode) NativeVpnEngine.StartResult.LocalProxyReady
            else NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }
        override suspend fun stop() { stops++ }
    }

    private class PreparedAwareEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var lastPrepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime? = null

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult =
            error("Typed prepared-session overload must be used.")

        override suspend fun start(
            configJson: String,
            disallowedApplications: List<String>,
        ): NativeVpnEngine.StartResult =
            error("Typed prepared-session overload must be used.")

        override suspend fun start(
            prepared: NativeVpnSessionPreparationUseCase.Outcome.ReadyForRuntime,
        ): NativeVpnEngine.StartResult {
            starts++
            lastPrepared = prepared
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class PolicyAwareEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0
        var lastPolicy: List<String> = emptyList()
        var lastConfig: String? = null

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult =
            error("The policy-aware overload must be used.")

        override suspend fun start(
            configJson: String,
            disallowedApplications: List<String>,
        ): NativeVpnEngine.StartResult {
            starts++
            lastConfig = configJson
            lastPolicy = disallowedApplications
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
        }
    }

    private class LegacyEngine : NativeVpnEngine {
        var starts = 0
        var stops = 0

        override suspend fun start(configJson: String): NativeVpnEngine.StartResult {
            starts++
            return NativeVpnEngine.StartResult.AuthenticatedPacketPathReady
        }

        override suspend fun stop() {
            stops++
        }
    }
}
