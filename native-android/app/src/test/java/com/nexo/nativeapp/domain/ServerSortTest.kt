package com.nexo.nativeapp.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerSortTest {
    private fun profile(id: String, name: String, order: Int) =
        ProfileReference(id = id, displayName = name, secretKey = "cipher", sortOrder = order)

    private val profiles = listOf(profile("b", "beta", 1), profile("c", "Alpha", 2), profile("a", "gamma", 0))

    private fun ids(sort: ServerSort, latencies: Map<String, Long> = emptyMap()) =
        sortServers(profiles, sort, latencies).map { it.id }

    @Test
    fun sortsByDateAndName() {
        assertEquals(listOf("a", "b", "c"), ids(ServerSort.OLDEST))
        assertEquals(listOf("c", "b", "a"), ids(ServerSort.NEWEST))
        assertEquals(listOf("c", "b", "a"), ids(ServerSort.NAME))
    }

    @Test
    fun pingPutsTimeoutsAndUntestedLast() {
        assertEquals(listOf("c", "a", "b"), ids(ServerSort.PING, mapOf("a" to -1L, "c" to 300L)))
    }

    @Test
    fun unknownKeyFallsBackToDate() {
        assertEquals(ServerSort.OLDEST, ServerSort.fromKey("nonsense"))
        assertEquals(ServerSort.PING, ServerSort.fromKey("ping"))
    }
}
