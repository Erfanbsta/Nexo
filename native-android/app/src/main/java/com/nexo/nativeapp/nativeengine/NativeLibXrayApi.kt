package com.nexo.nativeapp.nativeengine

import android.net.VpnService
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicReference

/**
 * Narrow, versioned boundary around the official XTLS/libXray Android binding.
 * Generated gomobile symbols are resolved reflectively; the pinned AAR remains
 * a required packaged runtime dependency.
 */
internal class NativeLibXrayApi(
    private val invokeRaw: (String) -> String = ::invokeOfficialLibXray,
) {
    fun registerSocketProtection(service: VpnService) {
        NativeLibXraySocketProtector.attach(service, ::invokeStatic)
    }
    fun registerStandaloneSocketProtection() = NativeLibXraySocketProtector.attachStandalone(::invokeStatic)
    fun detachStandaloneSocketProtection() = NativeLibXraySocketProtector.detachStandalone()

    fun detachSocketProtection(service: VpnService) {
        NativeLibXraySocketProtector.detach(service)
    }

    fun setDns(server: String) {
        require(server.matches(Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}:[0-9]{1,5}|\\[[0-9A-Fa-f:]+]:[0-9]{1,5}"))) {
            "libXray DNS endpoint must be a numeric IP address and port."
        }
        NativeLibXraySocketProtector.setDns(server, ::invokeStatic)
    }

    fun resetDns() {
        invokeStatic("resetDNS", emptyArray<Class<*>>(), emptyArray<Any>())
    }

    fun testXray(xrayJson: String) {
        validateConfigInput(xrayJson)
        invokeEnvelope("testXray", JSONObject().put("xrayJson", xrayJson))
    }

    fun runXray(xrayJson: String) {
        validateConfigInput(xrayJson)
        invokeEnvelope("runXray", JSONObject().put("xrayJson", xrayJson))
    }

    private fun validateConfigInput(xrayJson: String) {
        require(xrayJson.isNotBlank()) { "libXray config input must not be blank." }
        require(xrayJson.toByteArray(Charsets.UTF_8).size <= MAX_XRAY_CONFIG_BYTES) {
            "libXray config input exceeds the 2 MiB config limit."
        }
    }

    fun stopXray() {
        try {
            invokeEnvelope("stopXray")
        } finally {
            resetDns()
        }
    }

    fun isRunning(): Boolean = invokeEnvelope("getXrayState").optBoolean("running")

    fun xrayVersion(): String = invokeEnvelope("xrayVersion").optString("version")

    fun pingBatch(targets: List<NativeXrayPingTarget>): List<Long> {
        require(targets.isNotEmpty() && targets.size <= MAX_BATCH_SIZE) {
            "libXray pingBatch accepts between one and five outbound configs."
        }
        val configs = JSONArray()
        targets.forEach { target ->
            validateConfigInput(target.xrayJson)
            require(target.outboundTag.isNotBlank())
            configs.put(
                JSONObject()
                    .put("xrayJson", target.xrayJson)
                    .put("outboundTag", target.outboundTag),
            )
        }
        val payload = JSONObject()
            .put("configs", configs)
            .put("timeout", TIMEOUT_SECONDS)
            .put("url", PROBE_URL)
        val response = invokeEnvelope("pingBatch", payload)
        val results = response.optJSONArray("results")
            ?: error("libXray returned no pingBatch results.")
        check(results.length() == targets.size) {
            "libXray returned an incomplete pingBatch result set."
        }
        return List(results.length()) { index ->
            val item = results.getJSONObject(index)
            val success = item.opt("success") as? Boolean
                ?: error("libXray returned a pingBatch result without a boolean success field.")
            if (!success) {
                UNREACHABLE
            } else {
                val delay = item.opt("delay") as? Number
                    ?: error("libXray returned a successful pingBatch result without a numeric delay.")
                val delayMs = delay.toLong()
                check(delay.toDouble().isFinite() && delayMs >= 0L && delay.toDouble() == delayMs.toDouble()) {
                    "libXray returned an invalid successful pingBatch delay."
                }
                delayMs
            }
        }
    }

    private fun invokeEnvelope(method: String, payload: JSONObject? = null): JSONObject {
        val startedNanos = System.nanoTime()
        val payloadBytes = payload?.toString()?.toByteArray(Charsets.UTF_8)?.size ?: 0
        NativeDiagnosticsLogStore.info(
            "libXray API request started (method=$method, payloadBytes=$payloadBytes).",
        )
        try {
            val request = JSONObject().put("apiVersion", API_VERSION).put("method", method)
            if (payload != null) request.put("payload", payload)
            val requestJson = request.toString()
            val requestBytes = requestJson.toByteArray(Charsets.UTF_8).size
            check(requestBytes <= MAX_INVOKE_ENVELOPE_BYTES) {
                "The libXray request exceeds the upstream 16 MiB envelope limit."
            }
            val rawResponse = invokeRaw(requestJson)
            val responseBytes = rawResponse.toByteArray(Charsets.UTF_8).size
            check(responseBytes <= MAX_INVOKE_ENVELOPE_BYTES) {
                "The libXray response exceeds the upstream 16 MiB envelope limit."
            }
            val response = JSONObject(rawResponse)
            if (!response.optBoolean("success")) {
                val nativeError = response.optString("error")
                    .ifBlank { "The official libXray runtime operation failed." }
                throw IllegalStateException("libXray $method rejected the request: $nativeError")
            }
            val data = response.optJSONObject("data")
                ?: error("The official libXray runtime returned an invalid success envelope.")
            val elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L
            NativeDiagnosticsLogStore.info(
                "libXray API request succeeded (method=$method, requestBytes=$requestBytes, responseBytes=$responseBytes, durationMs=$elapsedMs).",
            )
            return data
        } catch (failure: Exception) {
            val elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L
            NativeDiagnosticsLogStore.warnFailure(
                "libXray API method=$method durationMs=$elapsedMs",
                failure,
            )
            throw failure
        }
    }

    private fun invokeStatic(name: String, parameterTypes: Array<Class<*>>, args: Array<Any>) {
        val binding = Class.forName(BINDING_CLASS)
        try {
            binding.getMethod(name, *parameterTypes).invoke(null, *args)
        } catch (failure: InvocationTargetException) {
            throw IllegalStateException("libXray $name failed.", failure.targetException)
        }
    }

    internal companion object {
        const val EXPECTED_XRAY_VERSION = "26.12.31"
        const val MAX_XRAY_CONFIG_BYTES = 2 * 1024 * 1024
        const val MAX_INVOKE_ENVELOPE_BYTES = 16 * 1024 * 1024
        const val API_VERSION = 3
        const val MAX_BATCH_SIZE = 5
        const val TIMEOUT_SECONDS = 8
        const val PROBE_URL = "https://www.google.com/generate_204"
        const val UNREACHABLE = -1L
        const val BINDING_CLASS = "libXray.LibXray"
    }
}

internal data class NativeXrayPingTarget(
    val xrayJson: String,
    val outboundTag: String,
)

private fun invokeOfficialLibXray(requestJson: String): String {
    val binding = Class.forName("libXray.LibXray")
    return try {
        binding.getMethod("invoke", String::class.java).invoke(null, requestJson) as? String
            ?: error("The official libXray binding returned an invalid response.")
    } catch (failure: InvocationTargetException) {
        throw IllegalStateException("The official libXray invocation failed.", failure.targetException)
    }
}

private object NativeLibXraySocketProtector {
    private val activeService = AtomicReference<VpnService?>()
    // pingBatch runs only after libXray has stopped and the VPN TUN has been
    // released. In that explicit disconnected state there is no tunnel to loop
    // into, so standalone Xray probes may keep their sockets unprotected.
    @Volatile private var standaloneSocketsAllowed = true
    @Volatile private var controller: Any? = null
    @Volatile private var dialerControllerRegistered = false
    @Volatile private var listenerControllerRegistered = false
    private val lock = Any()

    fun attachStandalone(invokeStatic: (String, Array<Class<*>>, Array<Any>) -> Unit) {
        synchronized(lock) {
            check(activeService.get() == null) { "Proxy Only cannot start while Nexo VPN socket protection is active." }
            standaloneSocketsAllowed = true
            val api = Class.forName("libXray.DialerController")
            val proxy = controller ?: Proxy.newProxyInstance(api.classLoader, arrayOf(api)) { instance, method, args ->
                when (method.name) {
                    "protectFd" -> {
                        val fd = (args?.firstOrNull() as? Number)?.toInt()
                        if (fd == null) false else {
                            val owner = activeService.get()
                            protectLibXraySocket(
                                fd = fd,
                                protect = owner?.let { service -> { socketFd: Int -> service.protect(socketFd) } },
                                allowUnprotectedWhenDisconnected = owner == null && standaloneSocketsAllowed,
                            )
                        }
                    }
                    "toString" -> "NexoLibXrayDialerController"
                    "hashCode" -> System.identityHashCode(instance)
                    "equals" -> instance === args?.firstOrNull()
                    else -> error("Unsupported libXray controller callback.")
                }
            }.also { controller = it }
            if (!dialerControllerRegistered) {
                invokeStatic("registerDialerController", arrayOf(api), arrayOf(proxy))
                dialerControllerRegistered = true
            }
            if (!listenerControllerRegistered) {
                invokeStatic("registerListenerController", arrayOf(api), arrayOf(proxy))
                listenerControllerRegistered = true
            }
        }
    }
    fun detachStandalone() {
        synchronized(lock) { if (activeService.get() == null) standaloneSocketsAllowed = true }
    }

    fun attach(
        service: VpnService,
        invokeStatic: (String, Array<Class<*>>, Array<Any>) -> Unit,
    ) {
        synchronized(lock) {
            standaloneSocketsAllowed = false
            activeService.set(service)
            val api = Class.forName("libXray.DialerController")
            val proxy = controller ?: Proxy.newProxyInstance(
                api.classLoader,
                arrayOf(api),
            ) { instance, method, args ->
                when (method.name) {
                    "protectFd" -> {
                        val fd = (args?.firstOrNull() as? Number)?.toInt()
                        if (fd == null) {
                            false
                        } else {
                            val owner = activeService.get()
                            protectLibXraySocket(
                                fd = fd,
                                protect = owner?.let { service ->
                                    { socketFd: Int -> service.protect(socketFd) }
                                },
                                allowUnprotectedWhenDisconnected =
                                    owner == null && standaloneSocketsAllowed,
                            )
                        }
                    }
                    "toString" -> "NexoLibXrayDialerController"
                    "hashCode" -> System.identityHashCode(instance)
                    "equals" -> instance === args?.firstOrNull()
                    else -> error("Unsupported libXray controller callback.")
                }
            }.also { controller = it }

            if (!dialerControllerRegistered) {
                invokeStatic("registerDialerController", arrayOf(api), arrayOf(proxy))
                dialerControllerRegistered = true
            }
            if (!listenerControllerRegistered) {
                invokeStatic("registerListenerController", arrayOf(api), arrayOf(proxy))
                listenerControllerRegistered = true
            }
        }
    }

    fun detach(service: VpnService) {
        synchronized(lock) {
            if (activeService.compareAndSet(service, null)) {
                // The session resource group closes libXray first, then the TUN,
                // and only then this protection resource. Re-enable direct sockets
                // only after that ordered teardown has reached this final resource.
                standaloneSocketsAllowed = true
            }
        }
    }

    fun setDns(
        server: String,
        invokeStatic: (String, Array<Class<*>>, Array<Any>) -> Unit,
    ) {
        val registered = controller ?: error("libXray socket protection is not registered.")
        val api = Class.forName("libXray.DialerController")
        invokeStatic("setDNS", arrayOf(api, String::class.java), arrayOf(registered, server))
    }
}


/**
 * Resolves the libXray socket callback for the current lifecycle state.
 * A missing owner fails closed by default. Direct sockets are permitted only
 * when the caller explicitly confirms that no VPN tunnel is active; while an
 * owner exists, VpnService.protect() must succeed to prevent VPN routing loops.
 */
internal fun protectLibXraySocket(
    fd: Int,
    protect: ((Int) -> Boolean)?,
    allowUnprotectedWhenDisconnected: Boolean = false,
): Boolean {
    if (protect == null) return allowUnprotectedWhenDisconnected
    // Never fall back to an unprotected socket when a live VpnService owner
    // exists: a failed protect() must remain a hard failure to prevent VPN loops.
    return runCatching { protect(fd) }.getOrDefault(false)
}
