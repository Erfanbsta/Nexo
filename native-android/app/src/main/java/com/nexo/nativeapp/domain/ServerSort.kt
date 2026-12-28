package com.nexo.nativeapp.domain

/** How Home orders servers. [key] is what gets stored. */
internal enum class ServerSort(val key: String, val label: String) {
    OLDEST("oldest", "Oldest first"),
    NEWEST("newest", "Newest first"),
    NAME("name", "Name"),
    PING("ping", "Lowest ping");

    companion object {
        fun fromKey(key: String?): ServerSort = entries.firstOrNull { it.key == key } ?: OLDEST
    }
}

/**
 * [latencies] holds the last completed ping test in milliseconds; a negative value is a timeout.
 * For [ServerSort.PING], servers that timed out or were never tested keep their date order at the end.
 */
internal fun sortServers(
    profiles: List<ProfileReference>,
    sort: ServerSort,
    latencies: Map<String, Long>,
): List<ProfileReference> {
    val byDate = profiles.sortedBy { it.sortOrder }
    return when (sort) {
        ServerSort.OLDEST -> byDate
        ServerSort.NEWEST -> byDate.asReversed()
        ServerSort.NAME -> byDate.sortedBy { it.displayName.lowercase() }
        ServerSort.PING -> byDate.sortedBy { latencies[it.id]?.takeIf { value -> value >= 0 } ?: Long.MAX_VALUE }
    }
}
