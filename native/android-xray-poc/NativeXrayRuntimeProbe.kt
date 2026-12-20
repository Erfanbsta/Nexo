package com.nexo.nexo_vpn.nativeengine

import java.io.ByteArrayOutputStream
import java.io.File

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

        val waiter = Thread({ process.waitFor() }, "nexo-xray-version-probe")
            .apply { isDaemon = true; start() }
        waiter.join(PROCESS_TIMEOUT_MILLIS)
        if (waiter.isAlive) {
            process.destroy()
            waiter.join(PROCESS_REAP_TIMEOUT_MILLIS)
            error("The Xray version probe timed out")
        }

        val output = ByteArrayOutputStream()
        process.inputStream.use { input ->
            val buffer = ByteArray(1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(output.size() + count <= MAX_OUTPUT_BYTES) {
                    "The Xray version response exceeded its limit"
                }
                output.write(buffer, 0, count)
            }
        }
        check(process.exitValue() == 0) { "The Xray version probe failed" }

        val text = String(output.toByteArray(), Charsets.UTF_8)
        val version = VERSION_PATTERN.find(text)?.groupValues?.get(1)
            ?: error("The packaged Xray runtime returned an unrecognized version")

        return RuntimeInfo(version)
    }

    private companion object {
        const val PROCESS_TIMEOUT_MILLIS = 5_000L
        const val PROCESS_REAP_TIMEOUT_MILLIS = 1_000L
        const val MAX_OUTPUT_BYTES = 8 * 1024
        val VERSION_PATTERN = Regex("(?m)^Xray\\s+([0-9]+\\.[0-9]+\\.[0-9]+)(?:\\s|$)")
    }
}
