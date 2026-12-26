package com.nexo.nativeapp.nativeengine

/**
 * Safe, non-sensitive categories for failures while resolving a stored profile.
 *
 * Never put a URI, hostname, UUID, password, raw exception message or engine output
 * in this type. Only the original exception class name is retained as metadata;
 * raw cause messages are deliberately excluded to prevent accidental disclosure.
 */
enum class NativeProfileResolutionFailure {
    PROFILE_NOT_FOUND,
    INVALID_PROFILE_ID,
    INVALID_STORED_PAYLOAD,
    DECRYPTION_FAILED,
    INVALID_ENCODING,
    INVALID_LEGACY_METADATA,
    UNSUPPORTED_PROTOCOL,
    INVALID_PROFILE_FORMAT,
    INTERNAL_ERROR,
}

open class NativeProfileResolutionException(
    val failure: NativeProfileResolutionFailure,
    cause: Throwable? = null,
) : IllegalArgumentException("Native profile resolution failed: ${failure.name}") {
    /** Exception class only; raw cause messages may contain profile or server data. */
    val causeType: String? = cause?.javaClass?.simpleName
}

/** Safe user-facing text; deliberately independent of exception messages and profile contents. */
fun NativeProfileResolutionFailure.toSafeUiMessage(): String = when (this) {
    NativeProfileResolutionFailure.PROFILE_NOT_FOUND ->
        "The selected profile no longer exists. Select another profile."
    NativeProfileResolutionFailure.INVALID_PROFILE_ID ->
        "The selected profile reference is invalid."
    NativeProfileResolutionFailure.INVALID_STORED_PAYLOAD ->
        "The saved profile data is empty, incomplete, or exceeds the supported size."
    NativeProfileResolutionFailure.DECRYPTION_FAILED ->
        "The saved profile could not be decrypted. Re-import it if the problem persists."
    NativeProfileResolutionFailure.INVALID_ENCODING ->
        "The saved profile contains invalid text encoding. Re-import the profile."
    NativeProfileResolutionFailure.INVALID_LEGACY_METADATA ->
        "The saved profile metadata is inconsistent. Re-import or repair the profile."
    NativeProfileResolutionFailure.UNSUPPORTED_PROTOCOL ->
        "This profile protocol is not supported by the Xray-only engine."
    NativeProfileResolutionFailure.INVALID_PROFILE_FORMAT ->
        "The profile format or one of its options is invalid."
    NativeProfileResolutionFailure.INTERNAL_ERROR ->
        "Nexo could not resolve this profile due to an internal error."
}
