package com.nexo.nativeapp.nativeengine

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small in-memory, privacy-safe diagnostic history for the Settings screen.
 *
 * Callers must pass curated status text only. Never pass profile data, endpoints,
 * credentials, raw exception messages, DNS contents, or configuration JSON.
 */
internal object NativeDiagnosticsLogStore {
    private const val TAG = "NexoVpnDiagnostics"
    private const val MAX_ENTRIES = 200

    data class Entry(
        val time: String,
        val level: String,
        val message: String,
    )

    private val lock = Any()
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val mutableEntries = MutableStateFlow<List<Entry>>(emptyList())
    val entries = mutableEntries.asStateFlow()

    fun info(message: String) = append("INFO", message)
    fun warn(message: String) = append("WARN", message)

    fun clear() {
        synchronized(lock) {
            mutableEntries.value = emptyList()
        }
    }

    private fun append(level: String, message: String) {
        val safeMessage = message.take(240)
        val entry = synchronized(lock) {
            Entry(formatter.format(Date()), level, safeMessage).also {
                mutableEntries.value = (mutableEntries.value + it).takeLast(MAX_ENTRIES)
            }
        }
        if (level == "WARN") {
            Log.w(TAG, safeMessage)
        } else {
            Log.i(TAG, safeMessage)
        }
    }
}
