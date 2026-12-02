package com.vayro.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Process
import android.system.OsConstants
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.*

import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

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
    private val watchdog: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private val attemptCounter = AtomicLong(0)
    @Volatile private var startupWatchdog: ScheduledFuture<*>? = null
    @Volatile private var startupTimedOut = false
    @Volatile private var commandServer: CommandServer? = null
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var stopping = false
    private val interfaceCallbacks = ConcurrentHashMap<InterfaceUpdateListener, ConnectivityManager.NetworkCallback>()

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
        if (commandServer != null) {
            publishState("error", "موتور اتصال از قبل فعال است؛ ابتدا قطع اتصال را بزنید.")
            return
        }
        val attempt = attemptCounter.incrementAndGet()
        startupTimedOut = false
        stopping = false
        publishState("connecting", "")
        Log.i(TAG, "VPN startup phase=begin attempt=$attempt")
        try {
            check(VayroApplication.runtimeReady) {
                "موتور sing-box آماده نیست: \${VayroApplication.runtimeError}"
            }
            check(VpnService.prepare(this) == null) { "مجوز VPN صادر نشده است" }

            Log.i(TAG, "VPN startup phase=create-command-server")
            val server = CommandServer(this, this)
            commandServer = server
            server.start()
            Log.i(TAG, "VPN startup phase=command-server-started")

            // Convert locally stored share links to the sing-box JSON schema.
            val singBoxConfig = SingBoxConfigConverter.buildTunConfig(config)
            Log.i(TAG, "VPN startup phase=config-converted")

            // Report a stalled native startup without closing libbox concurrently.
            startupWatchdog = watchdog.schedule({
                if (attemptCounter.get() == attempt && !startupTimedOut) {
                    startupTimedOut = true
                    Log.e(TAG, "VPN startup watchdog expired after 45 seconds")
                    publishState("error", "راه‌اندازی هسته بیش از ۴۵ ثانیه طول کشید. گزارش VAYRO را بررسی کنید.")
                    updateNotification("راه‌اندازی ناموفق؛ برای تلاش دوباره قطع اتصال را بزنید")
                }
            }, 45, TimeUnit.SECONDS)

            Log.i(TAG, "VPN startup phase=native-start")
            server.startOrReloadService(singBoxConfig, OverrideOptions())
            startupWatchdog?.cancel(false)
            startupWatchdog = null
            check(!startupTimedOut) { "راه‌اندازی هسته بیش از ۴۵ ثانیه طول کشید." }
            check(tunnel != null) { "هسته sing-box رابط VPN را ایجاد نکرد؛ گزارش VAYRO را بررسی کنید." }

            publishState("connected", "")
            updateNotification("متصل")
            Log.i(TAG, "VPN startup phase=connected")
        } catch (error: Exception) {
            startupWatchdog?.cancel(false)
            startupWatchdog = null
            Log.e(TAG, "VPN startup failed at attempt=$attempt", error)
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
        attemptCounter.incrementAndGet()
        startupWatchdog?.cancel(false)
        startupWatchdog = null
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
        attemptCounter.incrementAndGet()
        startupWatchdog?.cancel(false)
        watchdog.shutdownNow()
        executor.execute { stopTunnel() }
        executor.shutdown()
        super.onDestroy()
    }

    override fun localDNSTransport(): LocalDNSTransport? = null
    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true
    override fun autoDetectInterfaceControl(fd: Int) {
        check(protect(fd)) { "sing-box نتوانست سوکت خروجی را از تونل VPN محافظت کند" }
    }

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

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        closeDefaultInterfaceMonitor(listener)
        val cm = getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) = reportDefaultInterface(listener)
            override fun onLost(network: android.net.Network) = reportDefaultInterface(listener)
            override fun onCapabilitiesChanged(
                network: android.net.Network,
                networkCapabilities: NetworkCapabilities
            ) = reportDefaultInterface(listener)
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
            interfaceCallbacks[listener] = callback
            reportDefaultInterface(listener)
        } catch (error: Exception) {
            Log.w(TAG, "Could not monitor default network", error)
            listener.updateDefaultInterface("", -1, false, false)
        }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        val callback = interfaceCallbacks.remove(listener) ?: return
        runCatching {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback)
        }.onFailure { Log.w(TAG, "Could not unregister network callback", it) }
    }

    private fun reportDefaultInterface(listener: InterfaceUpdateListener) {
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            val network = cm.activeNetwork
            if (network == null) {
                listener.updateDefaultInterface("", -1, false, false)
                return
            }
            val props = cm.getLinkProperties(network)
            val caps = cm.getNetworkCapabilities(network)
            val name = props?.interfaceName
            val iface = name?.let { java.net.NetworkInterface.getByName(it) }
            if (iface == null || caps == null) {
                listener.updateDefaultInterface("", -1, false, false)
                return
            }
            val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            // Android does not expose Apple's Low Data Mode equivalent here.
            listener.updateDefaultInterface(iface.name, iface.index, metered, false)
        }.onFailure {
            Log.w(TAG, "Could not report default network", it)
            listener.updateDefaultInterface("", -1, false, false)
        }
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val cm = getSystemService(ConnectivityManager::class.java)
        val result = mutableListOf<io.nekohasekai.libbox.NetworkInterface>()
        val systemInterfaces = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        }.getOrDefault(emptyList())

        for (network in cm.allNetworks) {
            val props = cm.getLinkProperties(network) ?: continue
            val caps = cm.getNetworkCapabilities(network) ?: continue
            val name = props.interfaceName ?: continue
            val systemInterface = systemInterfaces.firstOrNull { it.name == name } ?: continue

            val item = io.nekohasekai.libbox.NetworkInterface().apply {
                this.name = name
                index = systemInterface.index
                mtu = runCatching { systemInterface.mtu }.getOrDefault(0)
                addresses = StringArray(systemInterface.interfaceAddresses.map {
                    "${it.address.hostAddress}/${it.networkPrefixLength}"
                }.iterator())
                dnsServer = StringArray(props.dnsServers.mapNotNull { it.hostAddress }.iterator())
                gateway = StringArray(
                    props.routes.filter { it.destination.prefixLength == 0 }
                        .mapNotNull { it.gateway?.hostAddress }.iterator()
                )
                type = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Libbox.InterfaceTypeWIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Libbox.InterfaceTypeCellular
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Libbox.InterfaceTypeEthernet
                    else -> Libbox.InterfaceTypeOther
                }
                var interfaceFlags = 0
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    interfaceFlags = interfaceFlags or OsConstants.IFF_UP or OsConstants.IFF_RUNNING
                }
                if (systemInterface.isLoopback) interfaceFlags = interfaceFlags or OsConstants.IFF_LOOPBACK
                if (systemInterface.isPointToPoint) interfaceFlags = interfaceFlags or OsConstants.IFF_POINTOPOINT
                if (systemInterface.supportsMulticast()) interfaceFlags = interfaceFlags or OsConstants.IFF_MULTICAST
                flags = interfaceFlags
                metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
            result.add(item)
        }
        return InterfaceArray(result.iterator())
    }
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

    private class InterfaceArray(
        private val iterator: Iterator<io.nekohasekai.libbox.NetworkInterface>
    ) : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = iterator.hasNext()
        override fun next(): io.nekohasekai.libbox.NetworkInterface? =
            if (iterator.hasNext()) iterator.next() else null
    }

    private class StringArray(values: Iterator<String>) : StringIterator {
        private val items = values.asSequence().toList()
        private var position = 0

        override fun len(): Int = items.size
        override fun hasNext(): Boolean = position < items.size
        override fun next(): String = items[position++]
    }
}
