package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException

/**
 * Runs Xray's config test mode against a resolved Xray JSON document.
 *
 * This validates engine schema only. It does not start a VPN, open a TUN device,
 * establish proxy traffic, or convert share links into Xray JSON.
 */
class NativeXrayConfigValidator(
    private val nativeLibraryDir: File,
    private val privateDirectory: File,
    private val assetInstaller: NativeXrayAssetInstaller,
    private val runtimeProbe: NativeXrayRuntimeProbe = NativeXrayRuntimeProbe(nativeLibraryDir, privateDirectory),
    private val commandRunner: CommandRunner = ProcessCommandRunner(),
) {
    fun validate(rawConfig: String): ValidationResult {
        if (rawConfig.isBlank()) return ValidationResult.InvalidInput
        if (rawConfig.toByteArray(Charsets.UTF_8).size > MAX_CONFIG_BYTES) {
            return ValidationResult.ConfigTooLarge
        }
        if (!NativeXrayConfigCompatibilityValidator.isSupported(rawConfig)) {
            return ValidationResult.UnsupportedFeature
        }
        if (!privateDirectory.isDirectory && !privateDirectory.mkdirs()) {
            return ValidationResult.RuntimeUnavailable
        }
        try {
            runtimeProbe.inspect()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Native Xray runtime validation was interrupted.").apply {
                initCause(interrupted)
            }
        } catch (_: Exception) {
            return ValidationResult.RuntimeUnavailable
        }
        val executable = File(nativeLibraryDir, XRAY_EXECUTABLE)

        val runtimeEnvironment = try {
            mutableMapOf<String, String>().also { assetInstaller.configureEnvironment(it) }
        } catch (_: Exception) {
            return ValidationResult.AssetsUnavailable
        }

        var configFile: File? = null
        var result: ValidationResult = ValidationResult.Rejected
        var cleanupSucceeded = true
        try {
            val tempConfig = File.createTempFile("nexo-xray-validate-", ".json", privateDirectory)
            configFile = tempConfig
            val permissionsRestricted =
                tempConfig.setReadable(false, false) &&
                    tempConfig.setWritable(false, false) &&
                    tempConfig.setReadable(true, true) &&
                    tempConfig.setWritable(true, true)
            if (!permissionsRestricted) {
                result = ValidationResult.StorageFailure
            } else {
                tempConfig.writeText(rawConfig, Charsets.UTF_8)
                val commandResult = commandRunner.run(
                    command = listOf(executable.absolutePath, "run", "-test", "-config", tempConfig.absolutePath),
                    workingDirectory = privateDirectory,
                    timeoutMillis = PROCESS_TIMEOUT_MILLIS,
                    maxOutputBytes = MAX_OUTPUT_BYTES,
                    environmentOverrides = runtimeEnvironment,
                )
                result = when {
                    commandResult.timedOut -> ValidationResult.TimedOut
                    commandResult.exitCode == 0 -> ValidationResult.Valid
                    else -> ValidationResult.Rejected
                }
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Native Xray config validation was interrupted.").apply {
                initCause(interrupted)
            }
        } catch (_: IOException) {
            result = ValidationResult.StorageFailure
        } catch (_: SecurityException) {
            result = ValidationResult.RuntimeUnavailable
        } catch (_: Exception) {
            result = ValidationResult.Rejected
        } finally {
            // Config files contain credentials. Never report successful validation if
            // the private temporary file could not be removed.
            cleanupSucceeded = runCatching {
                configFile?.let { file -> !file.exists() || file.delete() } ?: true
            }.getOrDefault(false)
        }
        return if (cleanupSucceeded) result else ValidationResult.StorageFailure
    }

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data object InvalidInput : ValidationResult
        data object UnsupportedFeature : ValidationResult
        data object ConfigTooLarge : ValidationResult
        data object RuntimeUnavailable : ValidationResult
        data object AssetsUnavailable : ValidationResult
        data object StorageFailure : ValidationResult
        data object TimedOut : ValidationResult
        data object Rejected : ValidationResult
    }

    data class CommandResult(val exitCode: Int, val timedOut: Boolean)

    fun interface CommandRunner {
        fun run(command: List<String>, workingDirectory: File, timeoutMillis: Long, maxOutputBytes: Int, environmentOverrides: Map<String, String>): CommandResult
    }

    private class ProcessCommandRunner : CommandRunner {
        override fun run(
            command: List<String>,
            workingDirectory: File,
            timeoutMillis: Long,
            maxOutputBytes: Int,
            environmentOverrides: Map<String, String>,
        ): CommandResult {
            val process = ProcessBuilder(command)
                .directory(workingDirectory)
                .redirectErrorStream(true)
                .apply {
                    NativeRuntimeEnvironment.apply(
                        environment = environment(),
                        parentEnvironment = System.getenv(),
                        overrides = environmentOverrides,
                        allowedOverrideKeys = setOf(
                            NativeXrayAssetInstaller.XRAY_ASSET_ENV,
                            NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS,
                        ),
                    )
                }
                .start()

            // Drain concurrently so a verbose native process cannot deadlock on a full pipe.
            val outputExceeded = java.util.concurrent.atomic.AtomicBoolean(false)
            val reader = Thread({
                val buffer = ByteArray(1024)
                try {
                    process.inputStream.use { stream ->
                        var consumed = 0
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            consumed += count
                            if (consumed > maxOutputBytes) {
                                outputExceeded.set(true)
                                NativeProcessCompat.destroyForcibly(process)
                                break
                            }
                        }
                    }
                } finally {
                    buffer.fill(0)
                }
            }, "nexo-xray-config-validation-output").apply {
                isDaemon = true
                start()
            }

            val waiter = Thread({ process.waitFor() }, "nexo-xray-config-validation-waiter").apply {
                isDaemon = true
                start()
            }
            try {
                waiter.join(timeoutMillis)
                if (waiter.isAlive) {
                    NativeProcessCompat.destroyForcibly(process)
                    waiter.join(REAP_TIMEOUT_MILLIS)
                    reader.join(REAP_TIMEOUT_MILLIS)
                    return CommandResult(exitCode = -1, timedOut = true)
                }
                reader.join(REAP_TIMEOUT_MILLIS)
                if (reader.isAlive) {
                    NativeProcessCompat.destroyForcibly(process)
                    runCatching { waiter.join(REAP_TIMEOUT_MILLIS) }
                    runCatching { reader.join(REAP_TIMEOUT_MILLIS) }
                    return CommandResult(exitCode = -1, timedOut = true)
                }
                return CommandResult(
                    exitCode = if (outputExceeded.get()) -1 else process.exitValue(),
                    timedOut = false,
                )
            } catch (interrupted: InterruptedException) {
                NativeProcessCompat.destroyForcibly(process)
                runCatching { waiter.join(REAP_TIMEOUT_MILLIS) }
                runCatching { reader.join(REAP_TIMEOUT_MILLIS) }
                Thread.currentThread().interrupt()
                throw interrupted
            }
        }
    }

    private companion object {
        const val XRAY_EXECUTABLE = "libxray.so"
        const val MAX_CONFIG_BYTES = 2 * 1024 * 1024
        const val MAX_OUTPUT_BYTES = 8 * 1024
        const val PROCESS_TIMEOUT_MILLIS = 10_000L
        const val REAP_TIMEOUT_MILLIS = 1_000L
    }
}
