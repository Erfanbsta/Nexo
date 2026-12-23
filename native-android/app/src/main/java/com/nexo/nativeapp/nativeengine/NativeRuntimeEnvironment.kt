package com.nexo.nativeapp.nativeengine

/** Shared environment boundary for every packaged Xray/tun2socks child process. */
internal object NativeRuntimeEnvironment {
    private const val MAX_INHERITED_VALUE_LENGTH = 8_192
    private const val MAX_OVERRIDE_ENTRIES = 4
    private const val MAX_OVERRIDE_VALUE_LENGTH = 4_096

    private val INHERITED_KEYS = setOf(
        "PATH",
        "LD_LIBRARY_PATH",
        "ANDROID_ROOT",
        "ANDROID_DATA",
        "ANDROID_RUNTIME_ROOT",
        "ANDROID_TZDATA_ROOT",
    )

    /**
     * ProcessBuilder inherits every app-process variable unless explicitly cleared.
     * Rebuild the environment from the small Android ELF runtime allowlist, then
     * apply only caller-approved, bounded values for the specific child.
     */
    fun apply(
        environment: MutableMap<String, String>,
        parentEnvironment: Map<String, String>,
        overrides: Map<String, String> = emptyMap(),
        allowedOverrideKeys: Set<String> = emptySet(),
    ) {
        require(overrides.size <= MAX_OVERRIDE_ENTRIES && overrides.all { (key, value) ->
            key in allowedOverrideKeys &&
                value.isNotBlank() &&
                value.length <= MAX_OVERRIDE_VALUE_LENGTH &&
                '\u0000' !in value
        }) { "Native runtime environment contains an unsupported or invalid entry." }

        environment.clear()
        parentEnvironment.forEach { (key, value) ->
            if (key in INHERITED_KEYS &&
                value.isNotBlank() &&
                value.length <= MAX_INHERITED_VALUE_LENGTH &&
                '\u0000' !in value
            ) {
                environment[key] = value
            }
        }
        environment.putAll(overrides)
    }
}
