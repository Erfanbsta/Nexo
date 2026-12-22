package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigValidatorTest {
    @Test
    fun blankConfigIsRejectedBeforeRuntimeLaunch() {
        val validator = validator { _, _, _, _ -> error("Runtime must not be invoked") }
        assertEquals(NativeXrayConfigValidator.ValidationResult.InvalidInput, validator.validate("  "))
    }

    @Test
    fun oversizedConfigIsRejectedBeforeRuntimeLaunch() {
        val validator = validator { _, _, _, _ -> error("Runtime must not be invoked") }
        val oversized = "x".repeat(2 * 1024 * 1024 + 1)
        assertEquals(NativeXrayConfigValidator.ValidationResult.ConfigTooLarge, validator.validate(oversized))
    }

    @Test
    fun unavailablePrivateDirectoryIsReportedWithoutLaunchingRuntime() {
        val root = createTempDir(prefix = "nexo-xray-validator-storage-test")
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply {
            writeText("test executable")
            setExecutable(true)
        }
        val privatePath = File(root, "private").apply { writeText("not a directory") }
        val validator = NativeXrayConfigValidator(nativeDir, privatePath) { _, _, _, _ ->
            error("Runtime must not be invoked when private storage is unavailable")
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.RuntimeUnavailable, validator.validate("{}"))
    }

    @Test
    fun successfulXrayConfigTestReturnsValidAndDeletesTemporaryFile() {
        var configPath: String? = null
        val validator = validator { command, _, timeout, maxOutput ->
            configPath = command.last()
            assertTrue(command.contains("-test"))
            assertTrue(timeout in 1..10_000)
            assertTrue(maxOutput in 1..8_192)
            NativeXrayConfigValidator.CommandResult(0, false)
        }

        assertEquals(NativeXrayConfigValidator.ValidationResult.Valid, validator.validate("{\"outbounds\":[]}"))
        assertFalse(File(requireNotNull(configPath)).exists())
    }

    @Test
    fun failedTemporaryConfigCleanupOverridesSuccessfulEngineValidation() {
        val validator = validator { command, _, _, _ ->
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
        val validator = validator { _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(1, false)
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.Rejected, validator.validate("{}"))
    }

    @Test
    fun timeoutIsReportedExplicitly() {
        val validator = validator { _, _, _, _ ->
            NativeXrayConfigValidator.CommandResult(-1, true)
        }
        assertEquals(NativeXrayConfigValidator.ValidationResult.TimedOut, validator.validate("{}"))
    }

    private fun validator(
        runner: NativeXrayConfigValidator.CommandRunner,
    ): NativeXrayConfigValidator {
        val root = createTempDir(prefix = "nexo-xray-validator-test")
        val nativeDir = File(root, "native").apply { mkdirs() }
        File(nativeDir, "libxray.so").apply {
            writeText("test executable")
            setExecutable(true)
        }
        val privateDir = File(root, "private").apply { mkdirs() }
        return NativeXrayConfigValidator(nativeDir, privateDir, runner)
    }
}
