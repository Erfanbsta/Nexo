package com.nexo.nativeapp.tunnel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.nexo.nativeapp.MainActivity
import com.nexo.nativeapp.R
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors

/**
 * The single owner of the TUN interface. Xray and hev both run inside this app,
 * and the app excludes itself from the VPN so that Xray's own sockets do not
 * loop back into the tunnel.
 */
class NexoTunnelService : VpnService() {
    private val worker = Executors.newSingleThreadExecutor()

    // Confined to the worker thread.
    private var tun: ParcelFileDescriptor? = null
    private var core: CoreController? = null
    private var hevStarted = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) {
            val link = intent.getStringExtra(EXTRA_LINK).orEmpty()
            enterForeground()
            worker.execute { start(link) }
        } else {
            worker.execute {
                stopTunnel(TunnelState.Phase.STOPPED)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        worker.execute {
            stopTunnel(TunnelState.Phase.STOPPED)
            stopSelf()
        }
    }

    override fun onDestroy() {
        worker.execute {
            if (tun != null || core != null) stopTunnel(TunnelState.Phase.STOPPED)
        }
        worker.shutdown()
        super.onDestroy()
    }

    private fun start(link: String) {
        if (tun != null) return
        TunnelState.update(TunnelState.Phase.STARTING)
        try {
            check(prepare(this) == null) { "VPN permission is missing." }
            val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            val socks = TunnelConfig.randomEndpoint(port)
            val config = TunnelConfig.xray(link, socks)

            Seq.setContext(applicationContext)
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            val controller = Libv2ray.newCoreController(object : CoreCallbackHandler {
                override fun startup(): Long = 0
                override fun shutdown(): Long = 0
                override fun onEmitStatus(code: Long, message: String?): Long = 0
            })
            core = controller
            // No TUN descriptor for Xray: hev reads the TUN and feeds the SOCKS inbound.
            controller.startLoop(config, 0)
            check(controller.isRunning) { "Xray did not start." }

            val descriptor = Builder()
                .setSession("Nexo")
                .setMtu(TunnelConfig.MTU)
                .addAddress(TunnelConfig.IPV4, 30)
                .addRoute("0.0.0.0", 0)
                .addAddress(TunnelConfig.IPV6, 126)
                .addRoute("::", 0)
                .addDnsServer(TunnelConfig.DNS)
                .addDisallowedApplication(packageName)
                .apply { if (Build.VERSION.SDK_INT >= 29) setMetered(false) }
                .establish() ?: error("Android refused to create the VPN interface.")
            tun = descriptor

            val hevConfig = File(filesDir, HEV_CONFIG_NAME)
            hevConfig.writeText(TunnelConfig.hev(socks))
            HevTunnel.load()
            check(HevTunnel.TProxyStartService(hevConfig.absolutePath, descriptor.fd)) { "Tunnel did not start." }
            hevStarted = true

            TunnelState.update(TunnelState.Phase.STARTED, "Checking the server…")
            TunnelState.update(TunnelState.Phase.STARTED, checkServer(controller))
        } catch (failure: Throwable) {
            // Messages from the engine can contain server details, so log the type only.
            Log.w(TAG, "Tunnel start failed: ${failure.javaClass.simpleName}")
            val reason = failure.message?.take(200) ?: failure.javaClass.simpleName
            stopTunnel(TunnelState.Phase.FAILED, reason)
            stopSelf()
        }
    }

    private fun checkServer(controller: CoreController): String = try {
        "Server answered in ${controller.measureDelay(DELAY_URL)} ms"
    } catch (_: Exception) {
        "Server check failed. Traffic will probably not pass."
    }

    private fun stopTunnel(finalPhase: TunnelState.Phase, detail: String = "") {
        TunnelState.update(TunnelState.Phase.STOPPING)
        if (hevStarted) {
            runCatching { HevTunnel.TProxyStopService() }
            hevStarted = false
        }
        runCatching { core?.stopLoop() }
        core = null
        runCatching { tun?.close() }
        tun = null
        File(filesDir, HEV_CONFIG_NAME).delete()
        stopForeground(true)
        TunnelState.update(finalPhase, detail)
    }

    private fun enterForeground() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "VPN connection", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        val notification = builder
            .setContentTitle("Nexo VPN is running")
            .setSmallIcon(R.drawable.ic_tunnel)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "NexoTunnel"
        private const val ACTION_START = "com.nexo.nativeapp.tunnel.START"
        private const val ACTION_STOP = "com.nexo.nativeapp.tunnel.STOP"
        private const val EXTRA_LINK = "link"
        private const val CHANNEL_ID = "nexo_tunnel"
        private const val NOTIFICATION_ID = 41
        private const val HEV_CONFIG_NAME = "hev-tunnel.yaml"
        private const val DELAY_URL = "https://www.gstatic.com/generate_204"

        fun start(context: Context, link: String) {
            val intent = Intent(context, NexoTunnelService::class.java).setAction(ACTION_START).putExtra(EXTRA_LINK, link)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, NexoTunnelService::class.java).setAction(ACTION_STOP))
        }
    }
}
