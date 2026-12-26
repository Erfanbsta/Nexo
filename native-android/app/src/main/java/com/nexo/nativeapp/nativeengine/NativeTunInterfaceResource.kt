package com.nexo.nativeapp.nativeengine

import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileDescriptor

/**
 * Owns the exact ParcelFileDescriptor returned by VpnService.Builder.establish().
 *
 * The descriptor remains valid while this resource is installed in the service's
 * one-shot resource owner. Native adapters may send [fileDescriptor] through
 * SCM_RIGHTS, but must not close or detach this owner-held descriptor themselves.
 */
internal class NativeTunInterfaceResource(
    private val parcelFileDescriptor: ParcelFileDescriptor,
) : Closeable {
    private val lock = Any()
    private val closeOnce = NativeCloseOnce()
    private var closed = false

    val rawFileDescriptor: Int
        get() = synchronized(lock) {
            check(!closed && !closeOnce.isClosed && parcelFileDescriptor.fileDescriptor.valid()) {
                "Native TUN descriptor is no longer available."
            }
            parcelFileDescriptor.fd
        }

    fun <T> withRawFileDescriptor(block: (Int) -> T): T = synchronized(lock) {
        check(!closed && !closeOnce.isClosed && parcelFileDescriptor.fileDescriptor.valid()) {
            "Native TUN descriptor is no longer available."
        }
        block(parcelFileDescriptor.fd)
    }

    val fileDescriptor: FileDescriptor
        get() = synchronized(lock) {
            check(!closed && !closeOnce.isClosed && parcelFileDescriptor.fileDescriptor.valid()) {
                "Native TUN descriptor is no longer available."
            }
            parcelFileDescriptor.fileDescriptor
        }

    /** Hold descriptor ownership stable across a bounded SCM_RIGHTS transfer. */
    fun <T> withFileDescriptor(block: (FileDescriptor) -> T): T = synchronized(lock) {
        check(!closed && !closeOnce.isClosed && parcelFileDescriptor.fileDescriptor.valid()) {
            "Native TUN descriptor is no longer available."
        }
        block(parcelFileDescriptor.fileDescriptor)
    }

    val isClosed: Boolean
        get() = closeOnce.isClosed

    override fun close() {
        closeOnce.close {
            synchronized(lock) {
                closed = true
                parcelFileDescriptor.close()
            }
        }
    }
}
