package com.nexo.nativeapp.nativeengine

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.Process as AndroidProcess
import android.system.Os
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

/**
 * Runs the official MasterDnsVPN client for one VPN session. Its DNS sockets are handed back over
 * an app-private Unix socket so they can be protected from the tunnel they carry.
 */
internal class NativeMasterDnsResource(
    private val service: VpnService,
    private val session: NativeMasterDnsSession,
) : Closeable {
    private val directory = File(service.noBackupFilesDir, DIRECTORY)
    private val resolverDirectory = File(service.noBackupFilesDir, RESOLVER_DIRECTORY)
    private val socketName = "nexo-masterdns-" + UUID.randomUUID()
    @Volatile private var closed = false
    @Volatile private var sessionInitialized = false
    private var protectServer: LocalServerSocket? = null
    private var process: Process? = null

    val isAlive: Boolean
        get() = !closed && synchronized(this) { process?.isAlive == true }

    /** Returns once the client has a server session and its SOCKS port accepts connections. */
    suspend fun start() {
        val binary = File(service.applicationInfo.nativeLibraryDir, BINARY)
        if (!binary.isFile) {
            throw IOException("MasterDNS is available only on ARM devices (arm64-v8a, armeabi-v7a).")
        }
        synchronized(this) {
            check(!closed && process == null) { "MasterDNS session resource is not startable." }
            directory.deleteRecursively()
            check(directory.mkdirs()) { "MasterDNS private directory could not be created." }
            val config = File(directory, "client_config.toml")
            check(resolverDirectory.isDirectory || resolverDirectory.mkdirs()) {
                "MasterDNS resolver cache directory could not be created."
            }
            val resolvers = File(resolverDirectory, session.resolverCacheFileName())
            if (!resolvers.isFile || resolvers.length() !in 1..MAX_RESOLVER_CACHE_BYTES) {
                resolvers.writeText(session.resolversFile())
            }
            config.writeText(session.clientToml(socketName))
            startProtectServer()
            val started = ProcessBuilder(
                binary.absolutePath,
                "-config", config.absolutePath,
                "-resolvers", resolvers.absolutePath,
            ).directory(directory).redirectErrorStream(true).start()
            process = started
            drainOutput(started)
        }
        NativeDiagnosticsLogStore.info("MasterDNS client started; waiting for a server session.")
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(READY_TIMEOUT_MILLIS)
        while (System.nanoTime() < deadline) {
            check(isAlive) { "The MasterDNS client stopped. Check the domain, key and encryption method." }
            if (sessionInitialized && portAccepts()) {
                // The settings file contains the key and is no longer needed.
                File(directory, "client_config.toml").delete()
                NativeDiagnosticsLogStore.info("MasterDNS server session is ready.")
                return
            }
            delay(250)
        }
        NativeDiagnosticsLogStore.warn("MasterDNS startup deadline expired before resolver MTU validation and session initialization completed; no final valid/rejected resolver count is available.")
        throw IOException("MasterDNS startup timed out before the resolver scan and server session were ready.")
    }

    private fun portAccepts(): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", session.port), 200) }
    }.isSuccess

    private fun startProtectServer() {
        val server = LocalServerSocket(socketName)
        protectServer = server
        thread(name = "nexo-masterdns-protect", isDaemon = true) {
            while (!closed) {
                val client = try { server.accept() } catch (_: IOException) { break }
                if (closed) {
                    runCatching { client.close() }
                    break
                }
                runCatching { protect(client) }
            }
        }
    }

    private fun protect(client: LocalSocket) {
        client.use {
            // Abstract sockets are visible to other apps; serve only this app's processes.
            if (it.peerCredentials.uid != AndroidProcess.myUid()) return
            if (it.inputStream.read() < 0) return
            val descriptors = it.ancillaryFileDescriptors.orEmpty()
            var protected = descriptors.isNotEmpty()
            descriptors.forEach { descriptor ->
                try {
                    ParcelFileDescriptor.dup(descriptor).use { copy ->
                        if (!service.protect(copy.fd)) protected = false
                    }
                } finally {
                    runCatching { Os.close(descriptor) }
                }
            }
            it.outputStream.write(if (protected) 1 else 0)
        }
    }

    /** The output is read so the process never blocks; server names and addresses are not logged. */
    private fun drainOutput(started: Process) {
        thread(name = "nexo-masterdns-output", isDaemon = true) {
            var latestValid = 0
            var latestRejected = 0
            var latestCompleted = 0
            var latestCandidateTotal = 0
            runCatching {
                started.inputStream.bufferedReader().forEachLine { line ->
                    // Upstream decorates INFO output with ANSI color codes and markup tags.
                    // Strip those before parsing the numeric resolver acceptance summary.
                    val plainLine = line
                        .replace(Regex("""\u001B\[[0-9;]*m"""), "")
                        .replace(Regex("""</?[A-Za-z]+>"""), "")
                    when {
                        "Testing MTU sizes for all resolver-domain pairs" in plainLine -> {
                            val parallelism = Regex("""parallel=(\d+)""").find(plainLine)?.groupValues?.get(1) ?: "unknown"
                            NativeDiagnosticsLogStore.info("MasterDNS resolver MTU validation started (parallelism=$parallelism).")
                        }
                        ("Accepted (" in plainLine || "Rejected (" in plainLine) -> {
                            val candidate = Regex("""(Accepted|Rejected)\s*\((\d+)/(\d+)\)""").find(plainLine)?.groupValues
                            val totals = Regex("""totals:\s*valid=(\d+),\s*rejected=(\d+)""").find(plainLine)?.groupValues
                            if (candidate != null && totals != null) {
                                val completed = candidate[2].toIntOrNull() ?: 0
                                val totalCandidates = candidate[3].toIntOrNull() ?: 0
                                latestCompleted = maxOf(latestCompleted, completed)
                                latestCandidateTotal = maxOf(latestCandidateTotal, totalCandidates)
                                latestValid = totals[1].toIntOrNull() ?: latestValid
                                latestRejected = totals[2].toIntOrNull() ?: latestRejected
                                if (completed > 0 && (completed % 10 == 0 || completed == totalCandidates)) {
                                    NativeDiagnosticsLogStore.info(
                                        "MasterDNS DNS validation progress ($completed/$totalCandidates; last=${candidate[1].lowercase()}, valid=${totals[1]}, rejected=${totals[2]}).",
                                    )
                                }
                            }
                        }
                        "MTU Testing Completed!" in plainLine ->
                            NativeDiagnosticsLogStore.info("MasterDNS resolver MTU validation completed.")
                        "Total valid resolvers after MTU testing:" in plainLine -> {
                            val counts = Regex("""Total valid resolvers after MTU testing:\s*(\d+)\s+of\s+(\d+)""")
                                .find(plainLine)?.groupValues
                            if (counts != null) {
                                val reportedValid = counts[1].toIntOrNull() ?: latestValid
                                val reportedTotal = counts[2].toIntOrNull() ?: latestCandidateTotal
                                NativeDiagnosticsLogStore.info(
                                    "MasterDNS MTU scan summary (valid=$latestValid, rejected=$latestRejected, processed=$latestCompleted, reportedValid=$reportedValid, totalCandidates=$reportedTotal).",
                                )
                            }
                        }
                        "No valid connections found after MTU testing" in plainLine ->
                            NativeDiagnosticsLogStore.warn("MasterDNS rejected all DNS resolvers during MTU validation (valid=$latestValid, rejected=$latestRejected, processed=$latestCompleted/$latestCandidateTotal). Check resolver reachability, tunnel domain delegation and server settings.")
                        "MTU tests failed" in plainLine ->
                            NativeDiagnosticsLogStore.warn("MasterDNS resolver MTU validation failed before session initialization.")
                        "Session initialization failed" in plainLine ->
                            NativeDiagnosticsLogStore.warn("MasterDNS server session initialization failed; the client will retry.")
                        "Session Initialized" in plainLine -> {
                            sessionInitialized = true
                            NativeDiagnosticsLogStore.info("MasterDNS session initialized.")
                        }
                        "Client startup failed" in plainLine -> NativeDiagnosticsLogStore.warn("MasterDNS rejected its settings.")
                    }
                }
            }
        }
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            process?.let { running ->
                running.destroy()
                if (!runCatching { running.waitFor(2, TimeUnit.SECONDS) }.getOrDefault(false)) {
                    running.destroyForcibly()
                }
            }
            process = null
            // accept() is not interrupted by close() on Android; connecting once wakes the thread.
            runCatching {
                LocalSocket().use { it.connect(android.net.LocalSocketAddress(socketName)) }
            }
            runCatching { protectServer?.close() }
            protectServer = null
            directory.deleteRecursively()
        }
    }

    companion object {
        const val BINARY = "libmasterdnsvpn.so"
        private const val DIRECTORY = "masterdns-session"
        private const val RESOLVER_DIRECTORY = "masterdns-resolvers"
        private const val MAX_RESOLVER_CACHE_BYTES = 1024L * 1024L
        private const val READY_TIMEOUT_MILLIS = 110_000L
    }
}
