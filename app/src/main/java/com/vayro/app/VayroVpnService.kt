package com.vayro.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.*

import java.util.concurrent.Executors

class VayroVpnService : VpnService(), PlatformInterface, CommandServerHandler {
    companion object {
        const val ACTION_CONNECT = "com.vayro.app.action.CONNECT"
        const val ACTION_DISCONNECT = "com.vayro.app.action.DISCONNECT"
        const val EXTRA_CONFIG = "config"
        private const val CHANNEL_ID = "vayro_vpn"
        private const val NOTIFICATION_ID = 4101
        private const val TAG = "VAYRO-VPN"
        private const val PREFS = "vayro_vpn_state"
    }

    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var commandServer: CommandServer? = null
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var stopping = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> executor.execute { stopTunnel() }
            ACTION_CONNECT -> {
                val config = intent.getStringExtra(EXTRA_CONFIG).orEmpty()
                if (config.isBlank()) {
                    publishState("error", "کانفیگ انتخاب‌شده خالی است")
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                createNotificationChannel()
                startForeground(NOTIFICATION_ID, buildNotification("در حال اتصال…"))
                executor.execute { startTunnel(config) }
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnel(config: String) {
        if (commandServer != null) return
        stopping = false
        publishState("connecting", "")
        try {
            check(VpnService.prepare(this) == null) { "مجوز VPN صادر نشده است" }
            val server = CommandServer(this, this)
            commandServer = server
            server.start()
            server.startOrReloadService(config, OverrideOptions())
            publishState("connected", "")
            updateNotification("متصل")
            Log.i(TAG, "sing-box service started")
        } catch (error: Exception) {
            Log.e(TAG, "VPN startup failed", error)
            publishState("error", error.message ?: "راه‌اندازی VPN ناموفق بود")
            runCatching { commandServer?.closeService() }
            runCatching { commandServer?.close() }
            commandServer = null
            runCatching { tunnel?.close() }
            tunnel = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopTunnel() {
        if (stopping) return
        stopping = true
        publishState("disconnecting", "")
        val server = commandServer
        commandServer = null
        runCatching { server?.closeService() }.onFailure { Log.w(TAG, "closeService failed", it) }
        runCatching { server?.close() }.onFailure { Log.w(TAG, "CommandServer close failed", it) }
        runCatching { tunnel?.close() }
        tunnel = null
        publishState("disconnected", "")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        stopping = false
    }

    override fun onRevoke() {
        executor.execute { stopTunnel() }
        super.onRevoke()
    }

    override fun onDestroy() {
        executor.execute { stopTunnel() }
        executor.shutdown()
        super.onDestroy()
    }

    override fun localDNSTransport(): LocalDNSTransport? = null
    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true
    override fun autoDetectInterfaceControl(fd: Int) { protect(fd) }

    override fun openTun(options: TunOptions): Int {
        check(VpnService.prepare(this) == null) { "مجوز VPN موجود نیست" }
        val builder = Builder().setSession("VAYRO").setMtu(options.mtu)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)

        val ipv4 = options.inet4Address
        while (ipv4.hasNext()) {
            val address = ipv4.next()
            builder.addAddress(address.address(), address.prefix())
        }
        val ipv6 = options.inet6Address
        while (ipv6.hasNext()) {
            val address = ipv6.next()
            builder.addAddress(address.address(), address.prefix())
        }

        if (options.autoRoute) {
            if (options.dnsMode.value != Libbox.DNSModeDisabled) {
                val dns = options.dnsServerAddress
                while (dns.hasNext()) builder.addDnsServer(dns.next())
            }
            builder.addRoute("0.0.0.0", 0)
            builder.addRoute("::", 0)

            val allowed = options.includePackage
            while (allowed.hasNext()) {
                val packageName = allowed.next()
                runCatching { builder.addAllowedApplication(packageName) }
                    .onFailure { Log.w(TAG, "Could not allow package $packageName", it) }
            }
            val disallowed = options.excludePackage
            while (disallowed.hasNext()) {
                val packageName = disallowed.next()
                runCatching { builder.addDisallowedApplication(packageName) }
                    .onFailure { Log.w(TAG, "Could not exclude package $packageName", it) }
            }
        }

        val descriptor = builder.establish() ?: error("Android نتوانست رابط VPN را ایجاد کند")
        tunnel?.close()
        tunnel = descriptor
        return descriptor.fd
    }

    override fun findConnectionOwner(ipProtocol: Int, sourceAddress: String, sourcePort: Int, destinationAddress: String, destinationPort: Int): ConnectionOwner =
        Libbox.findConnectionOwner(ipProtocol, sourceAddress, sourcePort, destinationAddress, destinationPort)

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {}
    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {}
    override fun getInterfaces(): NetworkInterfaceIterator = EmptyInterfaces()
    override fun underNetworkExtension(): Boolean = false
    override fun includeAllNetworks(): Boolean = false
    override fun readWIFIState(): WIFIState? = null
    override fun clearDNSCache() {}
    override fun sendNotification(notification: io.nekohasekai.libbox.Notification) {}
    override fun cancelNotification(identifier: String, typeID: Int) {}
    override fun startNeighborMonitor(listener: NeighborUpdateListener) {}
    override fun closeNeighborMonitor(listener: NeighborUpdateListener) {}
    override fun registerMyInterface(name: String) {}

    override fun usePlatformShell(): Boolean = false
    override fun checkPlatformShell() {}
    override fun openShellSession(user: PlatformUser, command: String, environ: StringIterator, term: String, rows: Int, cols: Int): ShellSession =
        throw UnsupportedOperationException("Shell integration is not enabled")
    override fun lookupUser(username: String): PlatformUser =
        throw UnsupportedOperationException("User lookup is not enabled")
    override fun lookupSFTPServer(): String =
        throw UnsupportedOperationException("SFTP is not enabled")
    override fun readSystemSSHHostKey(): String =
        throw UnsupportedOperationException("SSH host key access is not enabled")
    override fun tailscaleHostname(): String = "VAYRO"
    override fun usePlatformBridge(): Boolean = false
    override fun createBridge(options: BridgeOptions): BridgeSession =
        throw UnsupportedOperationException("Bridge mode is not enabled")

    override fun serviceStop() { executor.execute { stopTunnel() } }
    override fun serviceReload() {}
    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
        available = false
        enabled = false
    }
    override fun setSystemProxyEnabled(isEnabled: Boolean) {}
    override fun triggerNativeCrash() { throw UnsupportedOperationException("Not available") }
    override fun writeDebugMessage(message: String?) { Log.d(TAG, message.orEmpty()) }
    override fun connectSSHAgent(): Int = -1

    private fun publishState(state: String, error: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("state", state).putString("error", error).apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "VAYRO VPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder.setContentTitle("VAYRO").setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_warning).setOngoing(true).build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    private class EmptyInterfaces : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = false
        override fun next(): NetworkInterface? = null
    }
}
