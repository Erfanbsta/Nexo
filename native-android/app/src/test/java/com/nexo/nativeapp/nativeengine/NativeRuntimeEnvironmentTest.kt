package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeRuntimeEnvironmentTest {
    @Test
    fun keepsOnlyAndroidLoaderVariablesAndExplicitChildOverrides() {
        val environment = mutableMapOf(
            "INHERITED_SECRET" to "must-be-removed",
            "FLUTTER_VLESS_PROTECT_SOCKET" to "legacy-parent-socket",
            "XRAY_TUN_FD" to "99",
        )

        NativeRuntimeEnvironment.apply(
            environment = environment,
            parentEnvironment = mapOf(
                "PATH" to "/system/bin",
                "LD_LIBRARY_PATH" to "/system/lib64",
                "ANDROID_ROOT" to "/system",
                "ANDROID_DATA" to "/data",
                "UNTRUSTED_APP_SECRET" to "do-not-inherit",
                "FLUTTER_VLESS_PROTECT_SOCKET" to "old-socket",
                "XRAY_TUN_FD" to "42",
            ),
            overrides = mapOf(
                NativeXrayAssetInstaller.XRAY_ASSET_ENV to "/private/geodata",
                NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS to "/private/geodata",
            ),
            allowedOverrideKeys = setOf(
                NativeXrayAssetInstaller.XRAY_ASSET_ENV,
                NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS,
            ),
        )

        assertEquals("/system/bin", environment["PATH"])
        assertEquals("/system/lib64", environment["LD_LIBRARY_PATH"])
        assertEquals("/system", environment["ANDROID_ROOT"])
        assertEquals("/data", environment["ANDROID_DATA"])
        assertEquals("/private/geodata", environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV])
        assertEquals("/private/geodata", environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS])
        assertFalse(environment.containsKey("UNTRUSTED_APP_SECRET"))
        assertFalse(environment.containsKey("INHERITED_SECRET"))
        assertFalse(environment.containsKey("FLUTTER_VLESS_PROTECT_SOCKET"))
        assertFalse(environment.containsKey("XRAY_TUN_FD"))
    }

    @Test
    fun rejectsUnapprovedOrMalformedOverrides() {
        val environment = mutableMapOf("OLD_SECRET" to "remove")
        assertTrue(runCatching {
            NativeRuntimeEnvironment.apply(
                environment,
                emptyMap(),
                mapOf("UNTRUSTED_ENV" to "secret"),
                allowedOverrideKeys = setOf("SAFE_ENV"),
            )
        }.isFailure)
        assertTrue(runCatching {
            NativeRuntimeEnvironment.apply(
                environment,
                emptyMap(),
                mapOf("SAFE_ENV" to "bad\u0000value"),
                allowedOverrideKeys = setOf("SAFE_ENV"),
            )
        }.isFailure)
        assertTrue(environment.containsKey("OLD_SECRET"))
    }
}
