package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.InputStream

/**
 * Starts and owns one packaged Native runtime child without retaining its stdout/stderr.
 * This is process-lifecycle infrastructure only: it does not create a VPN/TUN, pass a
 * TUN descriptor, implement the protected-socket broker, or prove tunnel readiness.
 * Callers must run it off the main thread and must not report a connected VPN merely
 * because a child process remains alive.
 */
internal class NativeRuntimeChildProcess(
    private val nativeLibraryDir: File,
    private val workingDirectory: File,
    private val startupGraceMillis: Long = DEFAULT_STARTUP_GRACE_MILLIS,
    private val stopTimeoutMillis: Long = DEFAULT_STOP_TIMEOUT_MILLIS,
) {
    init {
        require(startupGraceMillis in 0..MAX_OPERATION_TIMEOUT_MILLIS)
        require(stopTimeoutMillis in 1..MAX_OPERATION_TIMEOUT_MILLIS)
    }

    /**
     * Starts a child and immediately returns a closeable session resource.
     * Register this resource last in NativeVpnSessionResourceGroup so it is
     * stopped before the TUN and protected broker are released.
     */
    fun startOwned(
        executableName: String,
        arguments: List<String>,
        environmentOverrides: Map<String, String> = emptyMap(),
    ): NativeRuntimeProcessResource =
        NativeRuntimeProcessResource(this, start(executableName, arguments, environmentOverrides))

    fun start(
        executableName: String,
        arguments: List<String>,
        environmentOverrides: Map<String, String> = emptyMap(),
    ): Process {
        require(EXECUTABLE_NAME.matches(executableName)) { "Native runtime executable name is invalid." }
        require(arguments.size <= MAX_ARGUMENT_COUNT) { "Native runtime command has too many arguments." }
        require(arguments.all { it.length <= MAX_ARGUMENT_LENGTH && '\u0000' !in it }) {
            "Native runtime command contains an invalid argument."
        }
        val nativeDir = nativeLibraryDir.canonicalFile
        val executable = File(nativeDir, executableName).canonicalFile
        require(executable.parentFile == nativeDir && executable.isFile && executable.canExecute()) {
            "The packaged Native runtime executable is unavailable."
        }
        val privateDir = workingDirectory.canonicalFile
        require(privateDir.isDirectory) { "Private Native runtime directory is unavailable." }

        val process = ProcessBuilder(buildList {
            add(executable.absolutePath)
            addAll(arguments)
        }).directory(privateDir).apply {
            // Runtime FD values must be assigned explicitly by the future
            // broker-backed adapter, never inherited from a legacy wrapper.
            environment().remove("FLUTTER_VLESS_PROTECT_SOCKET")
            environment().remove("XRAY_TUN_FD")
            environment().remove("xray.tun.fd")
            environment().putAll(environmentOverrides)
        }.start()

        try {
            // Drain both pipes but never retain or forward output: it may include server
            // endpoint details, profile metadata or credential-bearing data.
            drainAndDiscard(process.inputStream, "nexo-native-runtime-stdout")
            drainAndDiscard(process.errorStream, "nexo-native-runtime-stderr")

            if (startupGraceMillis > 0) Thread.sleep(startupGraceMillis)
            if (!NativeProcessCompat.isAlive(process)) {
                NativeProcessCompat.awaitExit(process, stopTimeoutMillis)
                error("Native runtime child exited during startup.")
            }
            return process
        } catch (failure: Throwable) {
            // Once ProcessBuilder.start() succeeds, every subsequent failure must
            // still reap the child; otherwise a failed adapter startup can orphan it.
            val reaped = runCatching {
                NativeProcessCompat.terminateAndReap(process, stopTimeoutMillis)
            }.getOrDefault(false)
            if (failure is InterruptedException) Thread.currentThread().interrupt()
            if (!reaped) {
                val cleanupFailure = IllegalStateException(
                    "Native runtime child could not be stopped and reaped after startup failure.",
                    failure,
                )
                throw cleanupFailure
            }
            throw failure
        }
    }

    fun stop(process: Process) {
        if (!NativeProcessCompat.isAlive(process)) {
            NativeProcessCompat.awaitExit(process, stopTimeoutMillis)
            return
        }
        process.destroy()
        if (!NativeProcessCompat.awaitExit(process, stopTimeoutMillis)) {
            if (!NativeProcessCompat.terminateAndReap(process, stopTimeoutMillis)) {
                error("Native runtime child could not be stopped and reaped.")
            }
        }
    }

    private fun drainAndDiscard(stream: InputStream, threadName: String) {
        Thread({
            val buffer = ByteArray(4096)
            try {
                stream.use { input ->
                    while (true) {
                        // Intentionally discard bytes; never log raw runtime output.
                        // A failed pipe read ends draining; process cleanup owns the child.
                        val count = runCatching { input.read(buffer) }.getOrDefault(-1)
                        if (count < 0) break
                    }
                }
            } finally {
                // Runtime output may contain profile metadata or credentials. Do not
                // leave the final pipe chunk resident in a long-lived heap buffer.
                buffer.fill(0)
            }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private const val DEFAULT_STARTUP_GRACE_MILLIS = 100L
        private const val DEFAULT_STOP_TIMEOUT_MILLIS = 3_000L
        private const val MAX_OPERATION_TIMEOUT_MILLIS = 30_000L
        private const val MAX_ARGUMENT_COUNT = 64
        private const val MAX_ARGUMENT_LENGTH = 4_096
        private const val MAX_ENVIRONMENT_ENTRIES = 4
        private const val MAX_ENVIRONMENT_VALUE_LENGTH = 4_096
        private val ALLOWED_ENVIRONMENT_KEYS = setOf(
            NativeXrayAssetInstaller.XRAY_ASSET_ENV,
            NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS,
            "FLUTTER_VLESS_PROTECT_SOCKET",
        )
        private val EXECUTABLE_NAME = Regex("[A-Za-z0-9._-]{1,128}")
    }
}
