package com.nexo.nativeapp.nativeengine

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Bounded, in-memory diagnostic history shared by the Settings viewer and Logcat.
 *
 * All messages pass through a defensive redaction layer. Callers must still avoid
 * passing profile JSON, credentials, endpoints, DNS payloads or subscription URLs.
 */
internal object NativeDiagnosticsLogStore {
    private const val TAG = "NexoVpnDiagnostics"
    private const val MAX_ENTRIES = 500
    private const val MAX_MESSAGE_LENGTH = 700
    private const val MAX_CAUSE_DEPTH = 5
    private const val MAX_STACK_FRAMES = 5

    data class Entry(
        val time: String,
        val level: String,
        val message: String,
    )

    private val lock = Any()
    private val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val processStartedNanos = System.nanoTime()
    private val sequence = AtomicLong(0)
    private val mutableEntries = MutableStateFlow<List<Entry>>(emptyList())
    val entries = mutableEntries.asStateFlow()

    private val urlPattern = Regex("""(?i)\b(?:https?|socks5?|vmess|vless|trojan|ss)://[^\s"'<>]+""")
    private val ipv4Pattern = Regex("""(?<![\w])(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?(?![\w])""")
    private val ipv6Pattern = Regex("""(?i)(?<![\w])\[?[0-9a-f]{0,4}:[0-9a-f:]{2,}\]?(?::\d{1,5})?(?![\w])""")
    private val uuidPattern = Regex("""(?i)\b[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\b""")
    private val authorizationAssignmentPattern = Regex(
        """(?i)(["']?authorization["']?\s*[:=]\s*)((?:Bearer|Basic|Digest)\s+[A-Za-z0-9._~+/=-]{8,}\b|"[^"]*"|'[^']*'|[^,\s}\]]+)""",
    )
    private val secretAssignmentPattern = Regex(
        """(?i)["']?\b(password|passwd|user(?:name)?|uuid|profile[_-]?id|(?:(?:access|refresh|id)[_-]?)?token|secret|client[_-]?secret|api[_-]?key|private[_-]?key|public[_-]?key|short[_-]?id|alter[_-]?id|cookie|server|address|host|endpoint|domain|sni|path|dns)["']?\s*[:=]\s*("[^"]*"|'[^']*'|[^,\s}\]]+)""",
    )
    private val bearerTokenPattern = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}\b""")
    private val longOpaqueValuePattern = Regex("""(?<![A-Za-z0-9])[A-Za-z0-9_+/=-]{48,}(?![A-Za-z0-9])""")

    fun info(message: String) = append("INFO", message)
    fun warn(message: String) = append("WARN", message)
    fun error(message: String) = append("ERROR", message)

    /** Records exception types, redacted messages and code locations without raw payloads. */
    fun warnFailure(stage: String, failure: Throwable) {
        val causes = generateSequence(failure) { it.cause }
            .take(MAX_CAUSE_DEPTH)
            .map { cause ->
                val type = cause.javaClass.simpleName.ifBlank { "Unknown" }
                val detail = cause.message
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::sanitizeForDiagnostics)
                if (detail == null) type else "$type: $detail"
            }
            .joinToString(" <- ")
        val frames = failure.stackTrace
            .take(MAX_STACK_FRAMES)
            .joinToString(" | ") { frame ->
                "${frame.className}#${frame.methodName}:${frame.lineNumber}"
            }
        warn("$stage failed (causes=$causes; frames=$frames).")
    }

    fun clear() {
        synchronized(lock) {
            mutableEntries.value = emptyList()
        }
    }

    private fun append(level: String, message: String) {
        val safeMessage = sanitizeForDiagnostics(message).take(MAX_MESSAGE_LENGTH)
        val rendered = synchronized(lock) {
            // Assign sequence numbers while holding the same lock used to append,
            // so concurrent writers cannot reorder the in-app history.
            val id = sequence.incrementAndGet()
            val elapsedMs = ((System.nanoTime() - processStartedNanos) / 1_000_000L).coerceAtLeast(0)
            val line = "#${id.toString().padStart(5, '0')} +${elapsedMs}ms $safeMessage"
            val entry = Entry(formatter.format(Date()), level, line)
            mutableEntries.value = (mutableEntries.value + entry).takeLast(MAX_ENTRIES)
            line
        }
        when (level) {
            "ERROR" -> Log.e(TAG, rendered)
            "WARN" -> Log.w(TAG, rendered)
            else -> Log.i(TAG, rendered)
        }
    }

    internal fun sanitizeForDiagnostics(input: String): String {
        var safe = input
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(urlPattern, "<redacted-url>")
            .replace(uuidPattern, "<redacted-uuid>")
            .replace(authorizationAssignmentPattern) { match ->
                val value = match.groupValues[2]
                if (value.startsWith("Bearer ", ignoreCase = true)) {
                    "${match.groupValues[1]}Bearer <redacted>"
                } else {
                    "${match.groupValues[1]}<redacted>"
                }
            }
            .replace(secretAssignmentPattern) { match -> "${match.groupValues[1]}=<redacted>" }
            .replace(bearerTokenPattern, "Bearer <redacted>")
            .replace(ipv4Pattern, "<redacted-ip>")
            .replace(ipv6Pattern, "<redacted-ip>")
            .replace(longOpaqueValuePattern, "<redacted-value>")
        safe = safe.replace(Regex("""\{[^{}]{0,1200}\}"""), "<redacted-object>")
        return safe.trim()
    }
}
