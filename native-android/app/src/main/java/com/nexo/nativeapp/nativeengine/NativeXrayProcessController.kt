package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Owns one Xray child process and its socket-protection broker for an already-owned
 * VPN service. It does not create VpnService/TUN or start the tun2socks forwarder.
 */
class NativeXrayProcessController(
    private val nativeLibraryDir: File,
    private val privateDirectory: File,
    private val assetInstaller: NativeXrayAssetInstaller,
    private val runtimeProbe: NativeXrayRuntimeProbe = NativeXrayRuntimeProbe(nativeLibraryDir, privateDirectory),
    private val processLauncher: ProcessLauncher = AndroidProcessLauncher,
    private val socksReadinessProbe: SocksReadinessProbe = AndroidSocksReadinessProbe,
) : NativeXrayProcessRuntime {
    private val lock = Any()
    @Volatile private var process: Process? = null
    @Volatile private var configFile: File? = null
    @Volatile private var activeBroker: NativeXraySocketProtectionBroker? = null
    @Volatile private var monitorThread: Thread? = null
    @Volatile private var starting = false
    @Volatile private var stopRequested = false

    val isAlive: Boolean
        get() = process?.let(NativeProcessCompat::isAlive) == true

    /**
     * Takes ownership of [broker] once the call passes the active-session guard.
     * The broker must belong to the same existing VpnService that owns the TUN.
     */
    override fun start(
        sessionConfig: NativeXraySessionConfig,
        broker: NativeXraySocketProtectionBroker,
        ownsGeneration: () -> Boolean,
        onUnexpectedExit: (exitCode: Int) -> Unit,
    ): Boolean {
        require(sessionConfig.localSocksPort in 1..65_535)
        require(sessionConfig.json.toByteArray(Charsets.UTF_8).size <= MAX_CONFIG_BYTES)
        synchronized(lock) {
            check(process == null && !starting && activeBroker == null) { "An Xray process is already active." }
            check(deletePrivateConfigLocked()) { "A previous private Xray config could not be removed." }
            starting = true
            stopRequested = false
            activeBroker = broker
        }

        var stagedConfig: File? = null
        var child: Process? = null
        try {
            ensurePrivateDirectory()
            runtimeProbe.inspect()
            val environment = mutableMapOf<String, String>()
            assetInstaller.configureEnvironment(environment)
            if (!ownsGeneration() || stopRequested || !broker.awaitVerified()) {
                if (!failStart(stagedConfig, broker)) {
                    throw IllegalStateException("An unstarted Xray session could not be cleaned up.")
                }
                return false
            }

            stagedConfig = File.createTempFile(CONFIG_PREFIX, CONFIG_SUFFIX, privateDirectory)
            writePrivateConfig(stagedConfig, sessionConfig.json)
            val executable = File(nativeLibraryDir, XRAY_EXECUTABLE)
            check(executable.isFile && executable.canExecute()) { "The packaged Xray executable is unavailable." }
            broker.configureXrayEnvironment(environment)

            if (!ownsGeneration() || stopRequested) return failStart(stagedConfig, broker)
            child = processLauncher.start(
                listOf(executable.absolutePath, "run", "-config", stagedConfig.absolutePath),
                privateDirectory,
                environment,
            )
            synchronized(lock) {
                process = child
                configFile = stagedConfig
                starting = false
            }
            startMonitor(child, broker, onUnexpectedExit)

            val ready = sessionConfig.withSocksCredentials { username, password ->
                socksReadinessProbe.awaitReady(
                    sessionConfig.localSocksPort,
                    username,
                    password,
                    ownsGeneration = { ownsGeneration() && !stopRequested },
                    workerAlive = { NativeProcessCompat.isAlive(child) },
                )
            }
            if (!ready || !ownsGeneration() || stopRequested || !NativeProcessCompat.isAlive(child)) {
                if (!stop()) throw IllegalStateException("A failed Xray start could not be stopped safely.")
                return false
            }
            return true
        } catch (interrupted: InterruptedException) {
            val cleaned = if (child != null) stop() else failStart(stagedConfig, broker)
            Thread.currentThread().interrupt()
            if (!cleaned) throw IllegalStateException("Interrupted Xray startup could not be stopped safely.", interrupted)
            return false
        } catch (failure: Exception) {
            val cleaned = if (child != null) stop() else failStart(stagedConfig, broker)
            if (!cleaned) {
                failure.addSuppressed(IllegalStateException("The failed Xray attempt did not clean up completely."))
            }
            throw failure
        }
    }

    /** Stops Xray before closing its broker and deleting the credential-bearing config. */
    override fun stop(): Boolean {
        val child = synchronized(lock) {
            stopRequested = true
            if (starting && process == null) return false
            process
        }
        if (child != null) {
            child.destroy()
            if (!NativeProcessCompat.awaitExit(child, GRACEFUL_STOP_TIMEOUT_MILLIS)) {
                NativeProcessCompat.destroyForcibly(child)
            }
            if (!NativeProcessCompat.awaitExit(child, FORCED_STOP_TIMEOUT_MILLIS)) {
                return false
            }
        }

        val monitor = synchronized(lock) {
            if (process === child) process = null
            monitorThread
        }
        if (monitor != null && monitor !== Thread.currentThread()) {
            try {
                monitor.join(MONITOR_JOIN_TIMEOUT_MILLIS)
                if (monitor.isAlive) return false
                synchronized(lock) {
                    if (monitorThread === monitor) monitorThread = null
                }
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }

        val broker = synchronized(lock) { activeBroker }
        val brokerClosed = broker?.let { runCatching { it.close() }.isSuccess } ?: true
        if (brokerClosed && broker != null) {
            synchronized(lock) {
                if (activeBroker === broker) activeBroker = null
            }
        }
        val configDeleted = synchronized(lock) { deletePrivateConfigLocked() }
        return brokerClosed && configDeleted
    }

    private fun startMonitor(
        child: Process,
        broker: NativeXraySocketProtectionBroker,
        onUnexpectedExit: (Int) -> Unit,
    ) {
        val monitor = Thread({
            runCatching {
                child.inputStream.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (input.read(buffer) >= 0) {
                        // Drain logs without retaining config contents or unbounded output.
                    }
                }
            }
            val exitCode = runCatching { child.waitFor() }.getOrDefault(-1)
            val notify = synchronized(lock) {
                if (process === child && !stopRequested) {
                    process = null
                    deletePrivateConfigLocked()
                    true
                } else {
                    false
                }
            }
            if (notify) {
                val brokerClosed = runCatching { broker.close() }.isSuccess
                if (brokerClosed) {
                    synchronized(lock) {
                        if (activeBroker === broker) activeBroker = null
                    }
                }
                runCatching { onUnexpectedExit(exitCode) }
            }
        }, MONITOR_THREAD_NAME).apply {
            isDaemon = true
            start()
        }
        synchronized(lock) { monitorThread = monitor }
    }

    private fun ensurePrivateDirectory() {
        if (!privateDirectory.isDirectory && !privateDirectory.mkdirs()) {
            throw IOException("Private Xray config directory is unavailable.")
        }
        if (!privateDirectory.canWrite()) {
            throw IOException("Private Xray config directory is not writable.")
        }
    }

    private fun writePrivateConfig(file: File, json: String) {
        if (!file.setReadable(false, false) ||
            !file.setWritable(false, false) ||
            !file.setReadable(true, true) ||
            !file.setWritable(true, true)
        ) {
            throw IOException("Could not restrict private Xray config permissions.")
        }
        FileOutputStream(file).use { output ->
            output.write(json.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
    }

    private fun failStart(config: File?, broker: NativeXraySocketProtectionBroker): Boolean {
        val configDeleted = synchronized(lock) {
            starting = false
            configFile = config
            deletePrivateConfigLocked()
        }
        val brokerClosed = runCatching { broker.close() }.isSuccess
        if (brokerClosed) {
            synchronized(lock) {
                if (activeBroker === broker) activeBroker = null
            }
        }
        return configDeleted && brokerClosed
    }

    private fun deletePrivateConfigLocked(): Boolean {
        val file = configFile
        val deleted = file == null || !file.exists() || file.delete()
        if (deleted) configFile = null
        return deleted
    }

    fun interface ProcessLauncher {
        fun start(command: List<String>, workingDirectory: File, environment: Map<String, String>): Process
    }

    fun interface SocksReadinessProbe {
        fun awaitReady(port: Int, username: String, password: String, ownsGeneration: () -> Boolean, workerAlive: () -> Boolean): Boolean
    }

    private object AndroidProcessLauncher : ProcessLauncher {
        override fun start(command: List<String>, workingDirectory: File, environment: Map<String, String>): Process =
            ProcessBuilder(command)
                .directory(workingDirectory)
                .redirectErrorStream(true)
                .apply {
                    val childEnvironment = environment()
                    childEnvironment.remove("XRAY_TUN_FD")
                    childEnvironment.remove("xray.tun.fd")
                    childEnvironment.putAll(environment)
                }
                .start()
    }

    private object AndroidSocksReadinessProbe : SocksReadinessProbe {
        override fun awaitReady(
            port: Int,
            username: String,
            password: String,
            ownsGeneration: () -> Boolean,
            workerAlive: () -> Boolean,
        ): Boolean {
            require(port in 1..65_535)
            val userBytes = username.toByteArray(Charsets.UTF_8)
            val passwordBytes = password.toByteArray(Charsets.UTF_8)
            require(userBytes.size in 1..255 && passwordBytes.size in 1..255)
            val deadline = System.nanoTime() + READY_TIMEOUT_MILLIS * NANOS_PER_MILLI
            while (System.nanoTime() < deadline) {
                if (!ownsGeneration() || !workerAlive()) return false
                try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(LOOPBACK_ADDRESS, port), SOCKET_CONNECT_TIMEOUT_MILLIS)
                        socket.soTimeout = SOCKS_HANDSHAKE_TIMEOUT_MILLIS
                        val input = DataInputStream(socket.getInputStream())
                        val output = DataOutputStream(socket.getOutputStream())
                        output.write(byteArrayOf(SOCKS_VERSION.toByte(), SOCKS_METHOD_COUNT.toByte(), SOCKS_PASSWORD_METHOD.toByte()))
                        output.flush()
                        if (input.readUnsignedByte() != SOCKS_VERSION ||
                            input.readUnsignedByte() != SOCKS_PASSWORD_METHOD
                        ) {
                            throw IOException("Local SOCKS listener did not negotiate password authentication.")
                        }
                        output.writeByte(SOCKS_AUTH_VERSION)
                        output.writeByte(userBytes.size)
                        output.write(userBytes)
                        output.writeByte(passwordBytes.size)
                        output.write(passwordBytes)
                        output.flush()
                        if (input.readUnsignedByte() != SOCKS_AUTH_VERSION ||
                            input.readUnsignedByte() != SOCKS_AUTH_SUCCESS
                        ) {
                            throw IOException("Local SOCKS listener rejected the session credentials.")
                        }
                    }
                    return ownsGeneration() && workerAlive()
                } catch (_: IOException) {
                    try {
                        Thread.sleep(READY_RETRY_DELAY_MILLIS)
                    } catch (interrupted: InterruptedException) {
                        throw interrupted
                    }
                }
            }
            return false
        }
    }

    private companion object {
        const val XRAY_EXECUTABLE = "libxray.so"
        const val CONFIG_PREFIX = "nexo-xray-"
        const val CONFIG_SUFFIX = ".json"
        const val MAX_CONFIG_BYTES = 2 * 1024 * 1024
        const val READY_TIMEOUT_MILLIS = 5_000L
        const val READY_RETRY_DELAY_MILLIS = 100L
        const val SOCKET_CONNECT_TIMEOUT_MILLIS = 250
        const val SOCKS_HANDSHAKE_TIMEOUT_MILLIS = 500
        const val SOCKS_VERSION = 5
        const val SOCKS_METHOD_COUNT = 1
        const val SOCKS_PASSWORD_METHOD = 2
        const val SOCKS_AUTH_VERSION = 1
        const val SOCKS_AUTH_SUCCESS = 0
        const val GRACEFUL_STOP_TIMEOUT_MILLIS = 1_000L
        const val FORCED_STOP_TIMEOUT_MILLIS = 1_000L
        const val MONITOR_JOIN_TIMEOUT_MILLIS = 1_000L
        const val MONITOR_THREAD_NAME = "nexo-xray-process-monitor"
        const val LOOPBACK_ADDRESS = "127.0.0.1"
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
