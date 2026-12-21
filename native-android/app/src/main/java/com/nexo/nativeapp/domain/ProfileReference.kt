package com.nexo.nativeapp.domain
/** Metadata only. Profile share links/configs belong in ProfileSecretStore, never Room/UI state. */
data class ProfileReference(
    val id: String,
    val displayName: String,
    val secretKey: String,
    val sortOrder: Int = 0,
    val groupName: String? = null,
) {
    fun isValid(): Boolean = id.isNotBlank() && displayName.isNotBlank() &&
        secretKey.isNotBlank() && sortOrder >= 0
}
