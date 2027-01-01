package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Measures profile latency using the appropriate probe for each supported profile type.
 *
 * Native Xray profiles use libXray pingBatch, which is only available while disconnected.
 * MasterDNS profiles use a separate bounded DNS resolver round-trip probe.
 * The Home screen therefore exposes this tester only in the disconnected state.
 * libXray accepts up to five configs per native call; two such calls run concurrently,
 * allowing up to ten configs to be measured at once without violating its batch limit.
 */
internal class NativeXrayOutboundLatencyTester(
    private val resolver: NativeProfileConfigResolver,
    private val assembler: NativeXrayConfigAssembler,
    private val libXray: NativeLibXrayApi = NativeLibXrayApi(),
    private val masterDnsLatencyTester: NativeMasterDnsResolverLatencyTester = NativeMasterDnsResolverLatencyTester(),
) {
    /** [onUpdate] receives the results known so far after each batch, for progress display. */
    suspend fun measure(
        profiles: List<ProfileReference>,
        onUpdate: (Map<String, Long>) -> Unit = {},
    ): Map<String, Long> =
        withContext(Dispatchers.IO) {
            val masterDnsResults = LinkedHashMap<String, Long>()
            val prepared = profiles.mapNotNull { profile ->
                try {
                    val resolved = resolver.resolveDetailed(profile.id)
                    if (resolved.masterDns != null) {
                        val latency = masterDnsLatencyTester.measure(resolved.masterDns.profile)
                        masterDnsResults[profile.id] = latency
                        onUpdate(LinkedHashMap(masterDnsResults))
                        return@mapNotNull null
                    }
                    val raw = resolved.configJson
                    val session = assembler.assemble(raw)
                    profile.id to NativeXrayPingTarget(
                        xrayJson = session.json,
                        outboundTag = session.latencyProbeOutboundTag,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    profile.id to null
                }
            }

            val measured = LinkedHashMap<String, Long>(profiles.size).apply {
                putAll(masterDnsResults)
            }
            prepared.forEach { (profileId, target) ->
                if (target == null) measured[profileId] = UNREACHABLE
            }
            onUpdate(LinkedHashMap(measured))
            val batches = prepared.filter { it.second != null }
                .map { it.first to requireNotNull(it.second) }
                .chunked(MAX_BATCH_SIZE)
            coroutineScope {
                batches.chunked(MAX_CONCURRENT_BATCHES).forEach { wave ->
                    wave.map { batch ->
                        async {
                            try {
                                val delays = libXray.pingBatch(batch.map { it.second })
                                synchronized(measured) {
                                    batch.forEachIndexed { index, (profileId, _) ->
                                        measured[profileId] = delays[index]
                                    }
                                    onUpdate(LinkedHashMap(measured))
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                synchronized(measured) {
                                    batch.forEach { (profileId, _) -> measured[profileId] = UNREACHABLE }
                                    onUpdate(LinkedHashMap(measured))
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
            LinkedHashMap(measured)
        }

    private companion object {
        const val MAX_BATCH_SIZE = 5
        const val MAX_CONCURRENT_BATCHES = 2
        const val UNREACHABLE = -1L
    }
}
