package com.nexo.nativeapp.domain
/**
 * Native profile metadata. `secretKey` stores only the encrypted payload envelope (ciphertext + IV);
 * plaintext share links/configs must never enter Room or UI state. The encryption key stays in
 * Android Keystore via ProfileSecretStore.
 */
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
