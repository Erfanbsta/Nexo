package com.nexo.nativeapp.nativeengine

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Starts the pinned tun2socks forwarder and transfers an already-established TUN FD.
 * It never creates a VpnService or TUN; the single service owner retains those duties.
 */
class NativeTun2SocksController(
    private val nativeLibraryDir: File,
    private val privateDirectory: File,
    private val processLauncher: ProcessLauncher = AndroidProcessLauncher,
    private val descriptorSender: DescriptorSender = AndroidDescriptorSender,
) : NativeTun2SocksRuntime {
    private val lock = Any()
    @Volatile private var process: Process? = null
    @Volatile private var configFile: File? = null
    @Volatile private var socketFile: File? = null
    @Volatile private var monitorThread: Thread? = null
    @Volatile private var starting = false
    @Volatile private var stopRequested = false

    val isAlive: Boolean
        get() = process?.let(NativeProcessCompat::isAlive) == true

    /**
     * Returns false if the generation was revoked, the worker exited, or the TUN FD
     * could not be transferred. The caller continues to own [tunFileDescriptor].
     */
    override fun start(
        tunFileDescriptor: FileDescriptor,
        sessionConfig: NativeXraySessionConfig,
        ownsGeneration: () -> Boolean,
        onUnexpectedExit: (exitCode: Int) -> Unit,
    ): Boolean {
        check(tunFileDescriptor.valid()) { "The established TUN descriptor is invalid." }
        synchronized(lock) {
            check(process == null && !starting) { "A tun2socks worker is already active." }
            check(deletePrivateFilesLocked()) { "Previous private tun2socks files could not be removed." }
            starting = true
            stopRequested = false
        }

        var stagedConfig: File? = null
        var stagedSocket: File? = null
        var child: Process? = null
        try {
            ensurePrivateDirectory()
            val executable = File(nativeLibraryDir, TUN2SOCKS_EXECUTABLE)
            check(executable.isFile && executable.canExecute()) {
                "The packaged TUN forwarder is unavailable."
            }

            val token = UUID.randomUUID().toString()
            stagedConfig = File.createTempFile(CONFIG_PREFIX, CONFIG_SUFFIX, privateDirectory)
            writePrivateConfig(stagedConfig, sessionConfig.tun2SocksYaml())
            stagedSocket = File(privateDirectory, "$SOCKET_PREFIX${token.take(12)}")
            check(!stagedSocket.exists()) { "The TUN descriptor socket path is already in use." }
            require(stagedSocket.absolutePath.toByteArray(Charsets.UTF_8).size <= MAX_SOCKET_PATH_BYTES) {
                "The private TUN descriptor socket path is too long."
            }

            if (!ownsGeneration() || stopRequested) {
                if (!failStart(stagedConfig, stagedSocket)) {
                    throw IllegalStateException("Could not clean up an unstarted tun2socks attempt.")
                }
                return false
            }
            child = processLauncher.start(
                listOf(
                    executable.absolutePath,
                    "-sock-path",
                    stagedSocket.absolutePath,
                    "-config",
                    stagedConfig.absolutePath,
                ),
                privateDirectory,
            )
            synchronized(lock) {
                process = child
                configFile = stagedConfig
                socketFile = stagedSocket
                starting = false
            }
            startMonitor(child, onUnexpectedExit)

            val transferred = descriptorSender.send(
                socketPath = stagedSocket.absolutePath,
                tunFileDescriptor = tunFileDescriptor,
                ownsGeneration = { ownsGeneration() && !stopRequested },
                workerAlive = { NativeProcessCompat.isAlive(child) },
            )
            if (!transferred || !ownsGeneration() || stopRequested || !NativeProcessCompat.isAlive(child)) {
                if (!stop()) throw IllegalStateException("A failed tun2socks start could not be stopped safely.")
                return false
            }
            return true
        } catch (failure: Exception) {
            val cleaned = if (child != null) stop() else failStart(stagedConfig, stagedSocket)
            if (!cleaned) {
                failure.addSuppressed(IllegalStateException("The failed tun2socks attempt did not clean up completely."))
            }
            if (failure is InterruptedException) {
                Thread.currentThread().interrupt()
                if (!cleaned) throw IllegalStateException("Interrupted tun2socks startup could not be stopped safely.", failure)
                return false
            }
            throw failure
        }
    }

    /**
     * Gracefully stops the worker, escalates to forcible termination, and removes
     * private config/socket files only after the child has exited.
     */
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
        return synchronized(lock) { deletePrivateFilesLocked() }
    }

    private fun startMonitor(child: Process, onUnexpectedExit: (Int) -> Unit) {
        val monitor = Thread({
            runCatching {
                child.inputStream.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (input.read(buffer) >= 0) {
                        // Drain native logs without retaining credentials or unbounded output.
                    }
                }
            }
            val exitCode = runCatching { child.waitFor() }.getOrDefault(-1)
            val notify = synchronized(lock) {
                if (process === child && !stopRequested) {
                    process = null
                    deletePrivateFilesLocked()
                    true
                } else {
                    false
                }
            }
            if (notify) runCatching { onUnexpectedExit(exitCode) }
        }, MONITOR_THREAD_NAME).apply {
            isDaemon = true
            start()
        }
        synchronized(lock) { monitorThread = monitor }
    }

    private fun ensurePrivateDirectory() {
        if (!privateDirectory.isDirectory && !privateDirectory.mkdirs()) {
            throw IOException("Private tun2socks directory is unavailable.")
        }
        if (!privateDirectory.canWrite()) {
            throw IOException("Private tun2socks directory is not writable.")
        }
    }

    private fun writePrivateConfig(file: File, yaml: String) {
        if (!file.setReadable(false, false) ||
            !file.setWritable(false, false) ||
            !file.setReadable(true, true) ||
            !file.setWritable(true, true)
        ) {
            throw IOException("Could not restrict private tun2socks config permissions.")
        }
        FileOutputStream(file).use { output ->
            output.write(yaml.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
    }

    private fun failStart(config: File?, socket: File?): Boolean =
        synchronized(lock) {
            starting = false
            configFile = config
            socketFile = socket
            deletePrivateFilesLocked()
        }

    private fun deletePrivateFilesLocked(): Boolean {
        val config = configFile
        val socket = socketFile
        val configDeleted = config == null || !config.exists() || config.delete()
        val socketDeleted = socket == null || !socket.exists() || socket.delete()
        if (configDeleted) configFile = null
        if (socketDeleted) socketFile = null
        return configDeleted && socketDeleted
    }

    fun interface ProcessLauncher {
        fun start(command: List<String>, workingDirectory: File): Process
    }

    fun interface DescriptorSender {
        fun send(
            socketPath: String,
            tunFileDescriptor: FileDescriptor,
            ownsGeneration: () -> Boolean,
            workerAlive: () -> Boolean,
        ): Boolean
    }

    private object AndroidProcessLauncher : ProcessLauncher {
        override fun start(command: List<String>, workingDirectory: File): Process =
            ProcessBuilder(command)
                .directory(workingDirectory)
                .redirectErrorStream(true)
                .apply {
                    environment().remove("FLUTTER_VLESS_PROTECT_SOCKET")
                    environment().remove("XRAY_TUN_FD")
                    environment().remove("xray.tun.fd")
                }
                .start()
    }

    private object AndroidDescriptorSender : DescriptorSender {
        override fun send(
            socketPath: String,
            tunFileDescriptor: FileDescriptor,
            ownsGeneration: () -> Boolean,
            workerAlive: () -> Boolean,
        ): Boolean {
            repeat(TRANSFER_ATTEMPTS) { attempt ->
                if (!ownsGeneration() || !workerAlive()) return false
                try {
                    LocalSocket().use { socket ->
                        socket.connect(
                            LocalSocketAddress(
                                socketPath,
                                LocalSocketAddress.Namespace.FILESYSTEM,
                            )
                        )
                        socket.soTimeout = SOCKET_READ_TIMEOUT_MILLIS
                        socket.setFileDescriptorsForSend(arrayOf(tunFileDescriptor))
                        try {
                            socket.outputStream.write(TUN_FD_TRANSFER_COMMAND)
                        } finally {
                            socket.setFileDescriptorsForSend(null)
                        }
                        socket.shutdownOutput()
                    }
                    return ownsGeneration() && workerAlive()
                } catch (_: Exception) {
                    if (!ownsGeneration() || !workerAlive()) return false
                    if (attempt < TRANSFER_ATTEMPTS - 1) {
                        try {
                            Thread.sleep(TRANSFER_RETRY_DELAY_MILLIS)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            return false
                        }
                    }
                }
            }
            return false
        }
    }

    private companion object {
        const val TUN2SOCKS_EXECUTABLE = "libtun2socks.so"
        const val CONFIG_PREFIX = "nexo-tun2socks-"
        const val CONFIG_SUFFIX = ".yaml"
        const val SOCKET_PREFIX = "fd-"
        const val MAX_SOCKET_PATH_BYTES = 100
        const val TUN_FD_TRANSFER_COMMAND = 32
        const val TRANSFER_ATTEMPTS = 10
        const val TRANSFER_RETRY_DELAY_MILLIS = 250L
        const val SOCKET_READ_TIMEOUT_MILLIS = 1_000
        const val GRACEFUL_STOP_TIMEOUT_MILLIS = 1_000L
        const val FORCED_STOP_TIMEOUT_MILLIS = 1_000L
        const val MONITOR_JOIN_TIMEOUT_MILLIS = 1_000L
        const val MONITOR_THREAD_NAME = "nexo-tun2socks-monitor"
    }
}
