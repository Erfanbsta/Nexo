package com.nexo.nativeapp.nativeengine

import java.io.Closeable
import java.io.File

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
    private val closeOnce = NativeCloseOnce()

    val isClosed: Boolean
        get() = closeOnce.isClosed

    internal fun fileForLaunch(): File {
        check(!closeOnce.isClosed && file.isFile) { "Native runtime config is no longer available." }
        return file
    }

    override fun close() {
        closeOnce.close { store.delete(file) }
    }

    internal fun existsForTest(): Boolean = file.exists()
}
