package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.InputStream

/**
 * Starts and owns one packaged Native runtime child without retaining its stdout/stderr.
 * It provides bounded, allowlisted environment overrides for the protected Xray
 * broker and app-private geodata, but does not create a VPN/TUN or prove readiness.
 * Callers must run it off the main thread and must not report a connected VPN merely
 * because a child process remains alive.
 */
internal class NativeRuntimeChildProcess(
    private val nativeLibraryDir: File,
    private val workingDirectory: File,
    private val startupGraceMillis: Long = DEFAULT_STARTUP_GRACE_MILLIS,
    private val stopTimeoutMillis: Long = DEFAULT_STOP_TIMEOUT_MILLIS,
    private val parentEnvironment: Map<String, String> = System.getenv(),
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
        require(environmentOverrides.size <= MAX_ENVIRONMENT_ENTRIES && environmentOverrides.all { (key, value) ->
            key in ALLOWED_ENVIRONMENT_KEYS && value.isNotBlank() &&
                value.length <= MAX_ENVIRONMENT_VALUE_LENGTH && '\u0000' !in value
        }) { "Native runtime environment contains an unsupported or invalid entry." }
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
            // Runtime FD values are never inherited from a legacy wrapper; only
            // explicitly allowlisted broker/geodata values may be reintroduced.
            // ProcessBuilder inherits the complete parent environment by default.
            // Start from an empty map and copy only Android loader/runtime variables
            // needed to execute packaged ELF binaries. Never leak unrelated app
            // environment entries into Xray or tun2socks.
            NativeRuntimeEnvironment.apply(
                environment = environment(),
                parentEnvironment = parentEnvironment,
                overrides = environmentOverrides,
                allowedOverrideKeys = ALLOWED_ENVIRONMENT_KEYS,
            )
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
        // Treat stopTimeoutMillis as one total budget, not one full timeout for
        // graceful shutdown plus another full timeout for forced termination.
        val deadlineNanos = System.nanoTime() +
            java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(stopTimeoutMillis)
        process.destroy()
        val gracefulWaitMillis = stopTimeoutMillis / 2
        if (NativeProcessCompat.awaitExit(process, gracefulWaitMillis)) return

        val remainingNanos = deadlineNanos - System.nanoTime()
        if (remainingNanos <= 0L) {
            error("Native runtime child could not be stopped within its total deadline.")
        }
        // Round a positive sub-millisecond remainder up to one bounded wait unit.
        val remainingMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(remainingNanos)
            .coerceAtLeast(1L)
        if (!NativeProcessCompat.terminateAndReap(process, remainingMillis)) {
            error("Native runtime child could not be stopped and reaped within its total deadline.")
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

        /**
         * Required by the pinned Android Xray protection overlay. This is an
         * explicit per-session override; values inherited from the app process
         * remain filtered and can never select another session's broker.
         */
        const val PROTECT_SOCKET_ENVIRONMENT_KEY = "FLUTTER_VLESS_PROTECT_SOCKET"

        private val ALLOWED_ENVIRONMENT_KEYS = setOf(
            NativeXrayAssetInstaller.XRAY_ASSET_ENV,
            NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS,
            PROTECT_SOCKET_ENVIRONMENT_KEY,
        )
        private val EXECUTABLE_NAME = Regex("[A-Za-z0-9._-]{1,128}")
    }
}
