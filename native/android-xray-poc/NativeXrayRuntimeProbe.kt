package com.nexo.nexo_vpn.nativeengine

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Minimal process-level proof that the pinned Android Xray runtime is executable
 * from the app's nativeLibraryDir. This deliberately does not own VpnService,
 * TUN descriptors, tun2socks, or an active connection.
 */
internal class NativeXrayRuntimeProbe(
    private val nativeLibraryDir: File,
    private val workingDirectory: File,
) {
    data class RuntimeInfo(val version: String)

    fun inspect(): RuntimeInfo {
        check(workingDirectory.isDirectory) { "Private runtime directory is unavailable" }

        val executable = File(nativeLibraryDir, "libxray.so")
        check(executable.isFile && executable.canExecute()) {
            "The packaged Xray executable is unavailable"
        }

        val process = ProcessBuilder(executable.absolutePath, "version")
            .directory(workingDirectory)
            .redirectErrorStream(true)
            .apply {
                // The socket broker is session-scoped and must never leak into a
                // standalone version probe or proxy-only process.
                environment().remove("FLUTTER_VLESS_PROTECT_SOCKET")
            }
            .start()

        if (!process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            process.waitFor(PROCESS_REAP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            error("The Xray version probe timed out")
        }

        val output = process.inputStream.use { it.readNBytes(MAX_OUTPUT_BYTES + 1) }
        check(output.size <= MAX_OUTPUT_BYTES) { "The Xray version response exceeded its limit" }
        check(process.exitValue() == 0) { "The Xray version probe failed" }

        val text = output.toString(Charsets.UTF_8)
        val version = VERSION_PATTERN.find(text)?.groupValues?.get(1)
            ?: error("The packaged Xray runtime returned an unrecognized version")

        return RuntimeInfo(version)
    }

    private companion object {
        const val PROCESS_TIMEOUT_SECONDS = 5L
        const val PROCESS_REAP_TIMEOUT_SECONDS = 1L
        const val MAX_OUTPUT_BYTES = 8 * 1024
        val VERSION_PATTERN = Regex("(?m)^Xray\\s+([0-9]+\\.[0-9]+\\.[0-9]+)(?:\\s|$)")
    }
}
