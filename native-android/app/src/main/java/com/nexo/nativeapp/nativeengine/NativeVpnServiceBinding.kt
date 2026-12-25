package com.nexo.nativeapp.nativeengine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Looper

/**
 * Owns exactly one explicit app-to-service binding for NativeXrayVpnService.
 *
 * Binding creates an inert service instance only; it does not request VPN
 * consent, enter foreground, or start a tunnel. The bound session coordinator owns
 * the explicit, consent-checked Native startup transaction.
 * The caller must keep this object for the UI/lifecycle scope that owns the
 * binding and call [unbind] when that scope ends.
 */
class NativeVpnServiceBinding(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Any()

    private var activeConnection: ServiceConnection? = null
    private var isBound = false

    /**
     * Starts an explicit local binding. Returns false if Android rejects it.
     * A second simultaneous binding through this owner is rejected.
     *
     * A service process death, binding death, or null binding releases this
     * owner so a later explicit connect can establish a fresh binding.
     */
    fun bind(
        onConnected: (NativeXrayVpnService) -> Unit,
        onDisconnected: () -> Unit,
    ): Boolean {
        checkMainThread()
        return synchronized(lock) {
            check(activeConnection == null) {
                "Native VPN service is already bound by this owner."
            }

            lateinit var connection: ServiceConnection
            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    if (!isCurrent(connection)) return
                    val service = (binder as? NativeXrayVpnService.LocalBinder)?.getService()
                    if (service == null) {
                        release(connection, unbindPlatform = true)
                        onDisconnected()
                    } else {
                        onConnected(service)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (isCurrent(connection)) {
                        // The service process died. Drop this binding so an explicit
                        // later connect can create a fresh service/coordinator pair.
                        release(connection, unbindPlatform = true)
                        onDisconnected()
                    }
                }

                override fun onBindingDied(name: ComponentName?) {
                    // Android may deliver a queued terminal callback after this
                    // connection has already been explicitly released/replaced.
                    // Never let an obsolete connection poison the current session.
                    if (isCurrent(connection)) {
                        release(connection, unbindPlatform = true)
                        onDisconnected()
                    }
                }

                override fun onNullBinding(name: ComponentName?) {
                    if (isCurrent(connection)) {
                        release(connection, unbindPlatform = true)
                        onDisconnected()
                    }
                }
            }

            activeConnection = connection
            // Mark ownership before bindService so an unusually fast callback
            // cannot be discarded as stale before the call returns.
            isBound = true
            try {
                val accepted = appContext.bindService(
                    Intent(appContext, NativeXrayVpnService::class.java),
                    connection,
                    Context.BIND_AUTO_CREATE,
                )
                if (!accepted && activeConnection === connection) {
                    activeConnection = null
                    isBound = false
                }
                accepted
            } catch (failure: SecurityException) {
                if (activeConnection === connection) {
                    activeConnection = null
                    isBound = false
                }
                throw failure
            } catch (failure: RuntimeException) {
                if (activeConnection === connection) {
                    activeConnection = null
                    isBound = false
                }
                throw failure
            }
        }
    }

    /**
     * Releases this owner's binding. State is cleared only after Android accepts
     * the unbind, so a failed release remains retryable by the lifecycle owner.
     */
    fun unbind() {
        checkMainThread()
        val connection = synchronized(lock) {
            val current = activeConnection ?: return
            current to isBound
        }
        if (connection.second) {
            // Do not swallow IllegalArgumentException or platform failures here:
            // close() must not claim the binding was released when it was not.
            appContext.unbindService(connection.first)
        }
        synchronized(lock) {
            if (activeConnection === connection.first) {
                activeConnection = null
                isBound = false
            }
        }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Native VPN service binding must be managed from the main thread."
        }
    }

    private fun isCurrent(connection: ServiceConnection): Boolean =
        synchronized(lock) {
            shouldHandleServiceBindingCallback(activeConnection, connection, isBound)
        }

    private fun release(connection: ServiceConnection, unbindPlatform: Boolean) {
        val shouldUnbind = synchronized(lock) {
            if (activeConnection !== connection) return
            unbindPlatform && isBound
        }
        // A failed platform release must remain visible to the lifecycle owner.
        // Keep the connection marked as owned so close()/unbind() can retry it.
        val released = !shouldUnbind ||
            runCatching { appContext.unbindService(connection) }.isSuccess
        if (released) {
            synchronized(lock) {
                if (activeConnection === connection) {
                    activeConnection = null
                    isBound = false
                }
            }
        }
    }
}


/** Reject callbacks queued by an obsolete Android ServiceConnection. */
internal fun shouldHandleServiceBindingCallback(
    activeConnection: Any?,
    callbackConnection: Any?,
    isBound: Boolean,
): Boolean = isBound && activeConnection === callbackConnection
