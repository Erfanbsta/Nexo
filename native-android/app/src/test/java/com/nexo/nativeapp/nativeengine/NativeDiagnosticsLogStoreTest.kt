package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeDiagnosticsLogStoreTest {
    @Test
    fun redactsEndpointsIdentifiersCredentialsAndOpaqueTokens() {
        val input = "connect https://example.com/path 192.0.2.10:443 123e4567-e89b-12d3-a456-426614174000 password=superSecret token=abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val safe = NativeDiagnosticsLogStore.sanitizeForDiagnostics(input)

        assertTrue(safe.contains("<redacted-url>"))
        assertTrue(safe.contains("<redacted-ip>"))
        assertTrue(safe.contains("<redacted-uuid>"))
        assertTrue(safe.contains("password=<redacted>"))
        assertTrue(safe.contains("token=<redacted>"))
        assertFalse(safe.contains("example.com"))
        assertFalse(safe.contains("192.0.2.10"))
        assertFalse(safe.contains("superSecret"))
        assertFalse(safe.contains("abcdefghijklmnopqrstuvwxyz"))
    }

    @Test
    fun redactsSerializedObjectsAndNormalizesMultilineErrors() {
        val safe = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            "native error:\n{\"server\":\"private.example\",\"password\":\"secret\"}\ninvalid config",
        )

        assertTrue(safe.contains("<redacted-object>"))
        assertFalse(safe.contains("private.example"))
        assertFalse(safe.contains("secret"))
        assertFalse(safe.contains("\n"))
    }
}
