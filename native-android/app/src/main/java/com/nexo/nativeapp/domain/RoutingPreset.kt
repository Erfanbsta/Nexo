package com.nexo.nativeapp.domain

/**
 * One-tap routing choices. They are ordinary lines in the custom routing rules, so the
 * existing parser and Xray assembly handle them and the user can see or edit them.
 */
internal enum class RoutingPreset(val label: String, val rules: List<String>, val first: Boolean = false) {
    LOCAL_NETWORK("Bypass local network", listOf("geoip:private => direct")),
    // Match both the .ir namespace and the maintained Iran domain category, plus Iranian IP ranges.
    // This follows v2rayNG's custom_routing_white_iran rule composition.
    IRAN(
        "Bypass Iran sites",
        listOf("domain:ir => direct", "geosite:category-ir => direct", "geoip:ir => direct"),
    ),
    // Blocking must win over the bypass rules, so it goes to the top.
    ADS("Block ads", listOf("geosite:category-ads-all => block"), first = true);

    fun isEnabled(source: String?): Boolean {
        val present = source.orEmpty().lineSequence().map(::canonical).toSet()
        return rules.all { canonical(it) in present }
    }

    fun apply(source: String?, enabled: Boolean): String {
        val matchers = rules.map { canonical(it).substringBefore("=>") }.toSet()
        val others = source.orEmpty().lines().filterNot { canonical(it).substringBefore("=>") in matchers }
            .dropLastWhile(String::isBlank)
        val result = when {
            !enabled -> others
            first -> rules + others
            else -> others + rules
        }
        return result.joinToString("\n")
    }

    companion object {
        private fun canonical(line: String): String = line.filterNot(Char::isWhitespace).lowercase()

        fun summary(source: String?): String {
            val count = source.orEmpty().lineSequence().map(String::trim)
                .count { it.isNotEmpty() && !it.startsWith("#") }
            return when {
                count == 0 -> "Off"
                count == 1 -> "1 rule"
                else -> "$count rules"
            }
        }
    }
}
