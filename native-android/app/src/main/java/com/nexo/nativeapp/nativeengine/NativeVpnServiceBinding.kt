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
 * consent, enter foreground, start a tunnel, or change Flutter's VPN ownership.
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
     * [onDisconnected] is also invoked for binding death or a null binding;
     * a transient process disconnection may later be followed by
     * [onConnected] if Android reconnects the same binding.
     */
    fun bind(
        onConnected: (NativeXrayVpnService) -> Unit,
        onDisconnected: () -> Unit,
    ): Boolean {
        checkMainThread()
        return synchronized(lock) {
        check(activeConnection == null) { "Native VPN service is already bound by this owner." }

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
                release(connection, unbindPlatform = true)
                onDisconnected()
            }

            override fun onNullBinding(name: ComponentName?) {
                release(connection, unbindPlatform = true)
                onDisconnected()
            }
        }

        activeConnection = connection
        try {
            val accepted = appContext.bindService(
                Intent(appContext, NativeXrayVpnService::class.java),
                connection,
                Context.BIND_AUTO_CREATE,
            )
            if (accepted) {
                isBound = true
            } else {
                activeConnection = null
            }
            accepted
        } catch (failure: SecurityException) {
            activeConnection = null
            throw failure
        } catch (failure: RuntimeException) {
            activeConnection = null
            throw failure
        }
        }
    }

    /** Releases this owner's binding. Safe to call repeatedly. */
    fun unbind() {
        checkMainThread()
        val connection = synchronized(lock) {
            val current = activeConnection ?: return
            activeConnection = null
            val shouldUnbind = isBound
            isBound = false
            current to shouldUnbind
        }
        if (connection.second) {
            runCatching { appContext.unbindService(connection.first) }
        }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Native VPN service binding must be managed from the main thread."
        }
    }

    private fun isCurrent(connection: ServiceConnection): Boolean =
        synchronized(lock) { activeConnection === connection && isBound }

    private fun release(connection: ServiceConnection, unbindPlatform: Boolean) {
        val shouldUnbind = synchronized(lock) {
            if (activeConnection !== connection) return
            activeConnection = null
            val wasBound = isBound
            isBound = false
            unbindPlatform && wasBound
        }
        if (shouldUnbind) {
            runCatching { appContext.unbindService(connection) }
        }
    }
}
