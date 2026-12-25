package com.nexo.nativeapp.migration

import kotlinx.coroutines.sync.Mutex

/**
 * Serializes Native profile mutations that perform read/validate/write sequences.
 * Room transactions protect writes, while this process-wide lock also protects
 * duplicate checks from concurrent profile, subscription, and edit operations.
 */
internal object NativeProfileMutationLock {
    val mutex = Mutex()
}
