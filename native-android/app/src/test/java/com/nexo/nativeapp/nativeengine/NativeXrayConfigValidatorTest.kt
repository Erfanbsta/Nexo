package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigValidatorTest {
    @Test
    fun blankConfigIsRejectedBeforeRuntimeLaunch() {
        val validator = validator { _, _, _, _, _ -> error("Runtime must not be invoked") }
        assertEquals(NativeXrayConfigValidator.ValidationResult.InvalidInput, validator.validate("  "))
    }

    @Test
    fun oversizedConfigIsRejectedBeforeRuntimeLaunch() {
        val validator = validator { _, _, _, _, _ -> error("Runtime must not be invoked") }
        val oversized = "x".repeat(2 * 1024 * 1024 + 1)
        assertEquals(NativeXrayConfigValidator.ValidationResult.ConfigTooLarge, validator.validate(oversized))
    }

    @Test
    fun unavailablePrivateDirectoryIsReportedWithoutLaunchingRuntime() {
        val root = createTempDir(prefix = "nexo-xray-validator-storage-test")
        val nativeDir = File(root, "native").apply { mkdirs() }
        installFakeRuntime(nativeDir)
        val privatePath = File(root, "private").apply { writeText("not a directory") }
        val assets = assetInstaller(File(root, "assets").apply { mkdirs() })
        val validator = NativeXrayConfigValidator(nativeDir, privatePath, assets) { _, _, _, _, _ ->
            error("Runtime must not be invoked when private storage is unavailable")
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable, validator.validate("{}"))
    }

    @Test
    fun unsupportedManagedTransportIsRejectedBeforeLaunchingXray() {
        val validator = validator(
            runner = { _, _, _, _, _ -> error("Unsupported managed transports must be rejected before process launch") },
            version = "wrong-version",
        )
        val config = """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"xdrive"}}]}"""
        assertEquals(NativeXrayConfigValidator.ValidationResult.UnsupportedFeature, validator.validate(config))
    }

    @Test
    fun wrongPinnedXrayVersionIsRejectedBeforeConfigTest() {
        val validator = validator(
            runner = { _, _, _, _, _ -> error("Config test must not run with an unpinned runtime") },
            version = "26.11.8",
        )
        assertEquals(NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable, validator.validate("{}"))
    }

    @Test
    fun unavailableBundledAssetsAreReportedWithoutLaunchingRuntime() {
        val root = createTempDir(prefix = "nexo-xray-validator-assets-test")
        val nativeDir = File(root, "native").apply { mkdirs() }
        installFakeRuntime(nativeDir)
        val privateDir = File(root, "private").apply { mkdirs() }
        val assetDir = File(root, "assets").apply { mkdirs() }
        val missingAssets = NativeXrayAssetInstaller(
            assetDir,
            NativeXrayAssetInstaller.AssetSource { throw IOException("asset unavailable") },
            NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
        )
        val validator = NativeXrayConfigValidator(nativeDir, privateDir, missingAssets) { _, _, _, _, _ ->
            error("Runtime must not be invoked when bundled geodata is unavailable")
        }

        assertEquals(NativeXrayConfigValidator.ValidationResult.AssetsUnavailable, validator.validate("{}"))
    }

    @Test
    fun successfulXrayConfigTestReturnsValidDeletesTemporaryFileAndSetsGeodataEnvironment() {
        var configPath: String? = null
        var environment: Map<String, String> = emptyMap()
        val validator = validator { command, _, timeout, maxOutput, runtimeEnvironment ->
            configPath = command.last()
            environment = runtimeEnvironment
            assertTrue(command.contains("-test"))
            assertTrue(timeout in 1L..10_000L)
            assertTrue(maxOutput in 1..8_192)
            NativeXrayConfigValidator.CommandResult(0, false)
        }

        assertEquals(NativeXrayConfigValidator.ValidationResult.Valid, validator.validate("{\"outbounds\":[]}"))
        assertFalse(File(requireNotNull(configPath)).exists())
        assertEquals(environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV], environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS])
        assertTrue(File(requireNotNull(environment[NativeXrayAssetInstaller.XRAY_ASSET_ENV])).isDirectory)
    }

    @Test
    fun failedTemporaryConfigCleanupOverridesSuccessfulEngineValidation() {
        val validator = validator { command, _, _, _, _ ->
            val configPath = File(command.last())
            assertTrue(configPath.delete())
            assertTrue(configPath.mkdir())
            File(configPath, "retained").writeText("sensitive config marker")
            NativeXrayConfigValidator.CommandResult(0, false)
        }

        assertEquals(
            NativeXrayConfigValidator.ValidationResult.StorageFailure,
            validator.validate("{}"),
        )
    }

    @Test
    fun nonzeroXrayExitReturnsRejectedWithoutExposingNativeOutput() {
        val validator = validator { _, _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(1, false)
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.Rejected, validator.validate("{}"))
    }

    @Test
    fun interruptedValidationPropagatesCancellationAndDeletesTemporaryConfig() {
        var configPath: String? = null
        val validator = validator { command, _, _, _, _ ->
            configPath = command.last()
            throw InterruptedException("cancelled")
        }

        try {
            val failure = runCatching { validator.validate("{}") }.exceptionOrNull()
            assertTrue(failure is CancellationException)
            assertFalse(File(requireNotNull(configPath)).exists())
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun timeoutIsReportedExplicitly() {
        val validator = validator { _, _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(-1, true)
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.TimedOut, validator.validate("{}"))
    }

    private fun validator(
        runner: NativeXrayConfigValidator.CommandRunner,
        version: String = "26.11.9",
    ): NativeXrayConfigValidator {
        val root = createTempDir(prefix = "nexo-xray-validator-test")
        val nativeDir = File(root, "native").apply { mkdirs() }
        val privateDir = File(root, "private").apply { mkdirs() }
        installFakeRuntime(nativeDir, version)
        return NativeXrayConfigValidator(
            nativeDir,
            privateDir,
            assetInstaller(File(root, "assets").apply { mkdirs() }),
            commandRunner = runner,
        )
    }

    private fun installFakeRuntime(nativeDir: File, version: String = "26.11.9") {
        File(nativeDir, "libxray.so").apply {
            writeText(
                """
                #!/bin/sh
                if [ "${'
        File(nativeDir, "libtun2socks.so").apply {
            writeText("#!/bin/sh\\nexit 0\\n")
            check(setExecutable(true))
        }
    }

    private fun assetInstaller(directory: File) = NativeXrayAssetInstaller(
        directory,
        NativeXrayAssetInstaller.AssetSource { name ->
            ByteArrayInputStream(
                when (name) {
                    NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                    NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                    else -> error("Unexpected asset name")
                }
            )
        },
        NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
    )
}
}1" = "version" ]; then
                  echo "Xray $version"
                elif [ "${'
        File(nativeDir, "libtun2socks.so").apply {
            writeText("#!/bin/sh\\nexit 0\\n")
            check(setExecutable(true))
        }
    }

    private fun assetInstaller(directory: File) = NativeXrayAssetInstaller(
        directory,
        NativeXrayAssetInstaller.AssetSource { name ->
            ByteArrayInputStream(
                when (name) {
                    NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                    NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                    else -> error("Unexpected asset name")
                }
            )
        },
        NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
    )
}
}1" = "native-services" ]; then
                  echo '{"stage":"capabilities","code":0,"managed_service_lifetimes":1}'
                fi
                """.trimIndent()
            )
            check(setExecutable(true))
        }
        File(nativeDir, "libtun2socks.so").apply {
            writeText("#!/bin/sh\\nexit 0\\n")
            check(setExecutable(true))
        }
    }

    private fun assetInstaller(directory: File) = NativeXrayAssetInstaller(
        directory,
        NativeXrayAssetInstaller.AssetSource { name ->
            ByteArrayInputStream(
                when (name) {
                    NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                    NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                    else -> error("Unexpected asset name")
                }
            )
        },
        NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
    )
}
