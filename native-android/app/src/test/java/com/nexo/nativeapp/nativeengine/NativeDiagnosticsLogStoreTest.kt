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

        val endpointSafe = NativeDiagnosticsLogStore.sanitizeForDiagnostics("server=proxy.example.com sni=cdn.example.net dns=1.1.1.1:53")
        assertTrue(endpointSafe.contains("server=<redacted>"))
        assertTrue(endpointSafe.contains("sni=<redacted>"))
        assertFalse(endpointSafe.contains("proxy.example.com"))
        assertFalse(endpointSafe.contains("cdn.example.net"))
    }

    @Test
    fun redactsBearerAuthorizationTokens() {
        val safe = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            "Authorization: Bearer shortSensitiveToken_123 and bearer abcdefghijklmnop",
        )

        assertTrue(safe.contains("Authorization: Bearer <redacted>"))
        assertFalse(safe.contains("shortSensitiveToken_123"))
        assertFalse(safe.contains("abcdefghijklmnop"))
    }

    @Test
    fun redactsCommonSnakeCaseAndApiCredentialFields() {
        val safe = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            """access_token=accessSecret refresh_token=refreshSecret api_key=apiSecret client_secret=clientSecret private_key=privateSecret""",
        )

        assertTrue(safe.contains("access_token=<redacted>"))
        assertTrue(safe.contains("refresh_token=<redacted>"))
        assertTrue(safe.contains("api_key=<redacted>"))
        assertTrue(safe.contains("client_secret=<redacted>"))
        assertTrue(safe.contains("private_key=<redacted>"))
        assertFalse(safe.contains("accessSecret"))
        assertFalse(safe.contains("refreshSecret"))
        assertFalse(safe.contains("apiSecret"))
        assertFalse(safe.contains("clientSecret"))
        assertFalse(safe.contains("privateSecret"))
    }

    @Test
    fun redactsAuthorizationValuesWithoutBearerScheme() {
        val safe = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            "authorization=Basic dXNlcjpwYXNz and Authorization: opaqueCredentialValue",
        )

        assertTrue(safe.contains("authorization=<redacted>"))
        assertTrue(safe.contains("Authorization: <redacted>"))
        assertFalse(safe.contains("dXNlcjpwYXNz"))
        assertFalse(safe.contains("opaqueCredentialValue"))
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

        val nestedJson = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            """{"metadata":{"profile":{"server":"nested.private.example","password":"deepSecretValue"}},"status":"invalid"}""",
        )
        assertFalse(nestedJson.contains("nested.private.example"))
        assertFalse(nestedJson.contains("deepSecretValue"))

        val quotedFields = NativeDiagnosticsLogStore.sanitizeForDiagnostics(
            """"server":"quoted.private.example","token":"quotedSecretValue"""",
        )
        assertFalse(quotedFields.contains("quoted.private.example"))
        assertFalse(quotedFields.contains("quotedSecretValue"))
    }
}
