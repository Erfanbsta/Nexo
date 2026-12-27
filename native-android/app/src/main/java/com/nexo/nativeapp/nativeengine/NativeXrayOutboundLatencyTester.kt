package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Measures outbound latency with the upstream libXray pingBatch API.
 *
 * libXray explicitly forbids pingBatch while its managed VPN instance is running.
 * The Home screen therefore exposes this tester only in the disconnected state.
 * Configs are submitted in batches of at most five, as required by libXray.
 */
internal class NativeXrayOutboundLatencyTester(
    private val resolver: NativeProfileConfigResolver,
    private val assembler: NativeXrayConfigAssembler,
    private val libXray: NativeLibXrayApi = NativeLibXrayApi(),
) {
    /** [onUpdate] receives the results known so far after each batch, for progress display. */
    suspend fun measure(
        profiles: List<ProfileReference>,
        onUpdate: (Map<String, Long>) -> Unit = {},
    ): Map<String, Long> =
        withContext(Dispatchers.IO) {
            val prepared = profiles.map { profile ->
                try {
                    val raw = resolver.resolve(profile.id)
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

            val measured = LinkedHashMap<String, Long>(profiles.size)
            prepared.forEach { (profileId, target) ->
                if (target == null) measured[profileId] = UNREACHABLE
            }
            onUpdate(LinkedHashMap(measured))
            prepared.filter { it.second != null }
                .map { it.first to requireNotNull(it.second) }
                .chunked(MAX_BATCH_SIZE)
                .forEach { batch ->
                    try {
                        val delays = libXray.pingBatch(batch.map { it.second })
                        batch.forEachIndexed { index, (profileId, _) ->
                            measured[profileId] = delays[index]
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        batch.forEach { (profileId, _) -> measured[profileId] = UNREACHABLE }
                    }
                    onUpdate(LinkedHashMap(measured))
                }
            measured
        }

    private companion object {
        const val MAX_BATCH_SIZE = 5
        const val UNREACHABLE = -1L
    }
}
