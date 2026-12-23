package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns one private per-session Xray config file.
 *
 * Register after the TUN and before dependent runtime processes. Reverse-order
 * teardown stops the child first, deletes its config second, then releases TUN.
 */
internal class NativeRuntimeConfigFileResource(
    private val store: NativeRuntimeConfigFile,
    private val file: File,
) : Closeable {
    private val closed = AtomicBoolean(false)

    val isClosed: Boolean
        get() = closed.get()

    internal fun fileForLaunch(): File {
        check(!closed.get() && file.isFile) { "Native runtime config is no longer available." }
        return file
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        store.delete(file)
    }

    internal fun existsForTest(): Boolean = file.exists()
}
