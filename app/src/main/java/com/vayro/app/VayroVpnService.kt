package com.vayro.app

import android.net.VpnService

/**
 * Android-recognized VPN service entry point.
 *
 * This service is intentionally not started yet: the native sing-box
 * CommandServer/platform-interface bridge must be completed before a tunnel
 * can safely be established.
 */
class VayroVpnService : VpnService()
