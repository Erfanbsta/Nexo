package com.nexo.nativeapp.nativeengine

import java.net.URI

/**
 * Parses share URIs while tolerating the unescaped spaces commonly found in display-name fragments.
 * Only the fragment is normalized; authority, credentials, path and query remain byte-for-byte intact.
 */
internal object NativeShareUri {
    fun parse(raw: String): URI {
        val fragmentStart = raw.indexOf('#')
        val normalized = if (fragmentStart < 0) raw else {
            raw.substring(0, fragmentStart + 1) +
                raw.substring(fragmentStart + 1).replace(" ", "%20")
        }
        return URI(normalized)
    }
}
