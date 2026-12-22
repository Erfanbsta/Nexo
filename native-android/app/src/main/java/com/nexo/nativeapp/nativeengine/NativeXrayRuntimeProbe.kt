package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Process-level check for the pinned APK-packaged Xray binary. It is not a VPN engine:
 * this probe never creates VpnService/TUN, starts tun2socks, or accepts user configs.
 */
class NativeXrayRuntimeProbe(
    private val nativeLibraryDir: File,
    private val workingDirectory: File,
) {
    data class RuntimeInfo(val version: String)

    fun inspect(): RuntimeInfo {
        check(workingDirectory.isDirectory) { "Private runtime directory is unavailable" }
        val executable = File(nativeLibraryDir, XRAY_EXECUTABLE)
        check(executable.isFile && executable.canExecute()) { "The packaged Xray executable is unavailable" }
        val tun2socks = File(nativeLibraryDir, TUN2SOCKS_EXECUTABLE)
        check(tun2socks.isFile && tun2socks.canExecute()) {
            "The packaged TUN forwarder is unavailable."
        }
        val process = ProcessBuilder(executable.absolutePath, "version")
            .directory(workingDirectory)
            .redirectErrorStream(true)
            .apply {
                environment().remove("FLUTTER_VLESS_PROTECT_SOCKET")
                environment().remove("XRAY_TUN_FD")
                environment().remove("xray.tun.fd")
            }
            .start()
        val output = ByteArrayOutputStream()
        val reader = Thread({
            process.inputStream.use { input ->
                val buffer = ByteArray(1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    synchronized(output) {
                        if (output.size() + count > MAX_OUTPUT_BYTES) {
                            process.destroyForcibly()
                            error("The Xray version response exceeded its limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
        }, "nexo-xray-version-output-reader").apply { isDaemon = true; start() }
        val waiter = Thread({ process.waitFor() }, "nexo-xray-version-probe")
            .apply { isDaemon = true; start() }
        try {
            waiter.join(PROCESS_TIMEOUT_MILLIS)
            if (waiter.isAlive) {
                process.destroyForcibly()
                waiter.join(PROCESS_REAP_TIMEOUT_MILLIS)
                reader.join(PROCESS_REAP_TIMEOUT_MILLIS)
                error("The Xray version probe timed out")
            }
            reader.join(PROCESS_REAP_TIMEOUT_MILLIS)
            check(!reader.isAlive) { "The Xray version output did not finish reading" }
        } catch (interrupted: InterruptedException) {
            process.destroyForcibly()
            runCatching { waiter.join(PROCESS_REAP_TIMEOUT_MILLIS) }
            runCatching { reader.join(PROCESS_REAP_TIMEOUT_MILLIS) }
            Thread.currentThread().interrupt()
            throw interrupted
        }
        val outputBytes = synchronized(output) { output.toByteArray() }
        val outputText = String(outputBytes, Charsets.UTF_8)
        check(process.exitValue() == 0) { "The Xray version probe failed" }
        val version = VERSION_PATTERN.find(outputText)?.groupValues?.get(1)
            ?: error("The packaged Xray runtime returned an unrecognized version")
        check(version == EXPECTED_XRAY_VERSION) {
            "The packaged Xray runtime does not match the pinned version."
        }
        return RuntimeInfo(version)
    }

    private companion object {
        const val XRAY_EXECUTABLE = "libxray.so"
        const val TUN2SOCKS_EXECUTABLE = "libtun2socks.so"
        const val EXPECTED_XRAY_VERSION = "26.11.9"
        const val PROCESS_TIMEOUT_MILLIS = 5_000L
        const val PROCESS_REAP_TIMEOUT_MILLIS = 1_000L
        const val MAX_OUTPUT_BYTES = 8 * 1024
        val VERSION_PATTERN = Regex("(?m)^Xray\\s+([0-9]+\\.[0-9]+\\.[0-9]+)(?:\\s|$)")
    }
}
