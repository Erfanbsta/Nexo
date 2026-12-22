package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-level check for the pinned APK-packaged Xray binary. It is not a VPN engine:
 * this probe never creates VpnService/TUN, starts tun2socks, or accepts user configs.
 */
class NativeXrayRuntimeProbe(
    private val nativeLibraryDir: File,
    private val workingDirectory: File,
) {
    data class RuntimeInfo(
        val version: String,
        val managedServiceCapabilities: Int,
    )

    fun inspect(): RuntimeInfo {
        check(workingDirectory.isDirectory) { "Private runtime directory is unavailable" }
        val executable = File(nativeLibraryDir, XRAY_EXECUTABLE)
        check(executable.isFile && executable.canExecute()) { "The packaged Xray executable is unavailable" }
        val tun2socks = File(nativeLibraryDir, TUN2SOCKS_EXECUTABLE)
        check(tun2socks.isFile && tun2socks.canExecute()) {
            "The packaged TUN forwarder is unavailable."
        }

        val versionOutput = runCommand(executable, listOf("version"), MAX_VERSION_OUTPUT_BYTES)
        check(versionOutput.exitCode == 0) { "The Xray version probe failed" }
        val versionText = decodeOutput(versionOutput.bytes, "The Xray version response is not valid UTF-8.")
        val version = VERSION_PATTERN.find(versionText)?.groupValues?.get(1)
            ?: error("The packaged Xray runtime returned an unrecognized version")
        check(version == EXPECTED_XRAY_VERSION) {
            "The packaged Xray runtime does not match the pinned version."
        }

        val capabilityOutput = runCommand(
            executable,
            listOf("native-services", "capabilities"),
            MAX_CAPABILITY_OUTPUT_BYTES,
        )
        check(capabilityOutput.exitCode == 0) { "The Xray managed-service capability probe failed." }
        val capabilities = NativeXrayManagedServiceCapabilities.parse(capabilityOutput.bytes)
        check(capabilities and NativeXrayManagedServiceCapabilities.GEODATA != 0) {
            "The packaged Xray runtime does not expose the required GeoIP/GeoSite capability."
        }
        return RuntimeInfo(version, capabilities)
    }

    private fun runCommand(executable: File, arguments: List<String>, maxOutputBytes: Int): CommandOutput {
        val process = ProcessBuilder(listOf(executable.absolutePath) + arguments)
            .directory(workingDirectory)
            .redirectErrorStream(true)
            .apply {
                environment().remove("FLUTTER_VLESS_PROTECT_SOCKET")
                environment().remove("XRAY_TUN_FD")
                environment().remove("xray.tun.fd")
            }
            .start()
        val output = ByteArrayOutputStream()
        val overflow = AtomicBoolean(false)
        val reader = Thread({
            process.inputStream.use { input ->
                val buffer = ByteArray(1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxOutputBytes) {
                        overflow.set(true)
                        process.destroyForcibly()
                        break
                    }
                    synchronized(output) { output.write(buffer, 0, count) }
                }
            }
        }, "nexo-xray-probe-output-reader").apply { isDaemon = true; start() }
        val waiter = Thread({ process.waitFor() }, "nexo-xray-probe-waiter")
            .apply { isDaemon = true; start() }

        try {
            waiter.join(PROCESS_TIMEOUT_MILLIS)
            if (waiter.isAlive) {
                process.destroyForcibly()
                waiter.join(PROCESS_REAP_TIMEOUT_MILLIS)
                reader.join(PROCESS_REAP_TIMEOUT_MILLIS)
                error("The Xray runtime probe timed out.")
            }
            reader.join(PROCESS_REAP_TIMEOUT_MILLIS)
            if (reader.isAlive) {
                process.destroyForcibly()
                runCatching { waiter.join(PROCESS_REAP_TIMEOUT_MILLIS) }
                runCatching { reader.join(PROCESS_REAP_TIMEOUT_MILLIS) }
                error("The Xray runtime output reader did not stop.")
            }
        } catch (interrupted: InterruptedException) {
            process.destroyForcibly()
            runCatching { waiter.join(PROCESS_REAP_TIMEOUT_MILLIS) }
            runCatching { reader.join(PROCESS_REAP_TIMEOUT_MILLIS) }
            Thread.currentThread().interrupt()
            throw interrupted
        }

        check(!overflow.get()) { "The Xray runtime probe response exceeded its limit." }
        check(!waiter.isAlive) { "The Xray runtime probe process could not be reaped." }
        return CommandOutput(process.exitValue(), synchronized(output) { output.toByteArray() })
    }

    private fun decodeOutput(bytes: ByteArray, errorMessage: String): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    } catch (failure: Exception) {
        throw IllegalStateException(errorMessage, failure)
    }

    private data class CommandOutput(val exitCode: Int, val bytes: ByteArray)

    private companion object {
        const val XRAY_EXECUTABLE = "libxray.so"
        const val TUN2SOCKS_EXECUTABLE = "libtun2socks.so"
        const val EXPECTED_XRAY_VERSION = "26.11.9"
        const val PROCESS_TIMEOUT_MILLIS = 5_000L
        const val PROCESS_REAP_TIMEOUT_MILLIS = 1_000L
        const val MAX_VERSION_OUTPUT_BYTES = 8 * 1024
        const val MAX_CAPABILITY_OUTPUT_BYTES = 4 * 1024
        val VERSION_PATTERN = Regex("(?m)^Xray\\s+([0-9]+\\.[0-9]+\\.[0-9]+)(?:\\s|$)")
    }
}
