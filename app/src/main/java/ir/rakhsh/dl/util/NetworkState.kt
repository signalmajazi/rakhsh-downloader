package ir.rakhsh.dl.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

class NetworkState(context: Context) {

    private val manager = context.getSystemService(ConnectivityManager::class.java)

    fun isOnline(): Boolean {
        val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isUnmetered(): Boolean {
        val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}

/** Calls back whenever a usable network appears, so paused downloads can pick up on their own. */
class NetworkMonitor(context: Context, private val onChange: (Boolean) -> Unit) {

    private val manager = context.getSystemService(ConnectivityManager::class.java)

    @Volatile
    private var active: Network? = null

    @Volatile
    private var lastReported: Boolean? = null

    private fun report(online: Boolean, force: Boolean = false) {
        if (!force && lastReported == online) return
        lastReported = online
        onChange(online)
    }

    private fun hasUsableNetwork(): Boolean {
        val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // A new default network is a handover: wake the queue even if we were already
            // online, because sockets on the old network are dead now.
            active = network
            report(true, force = true)
        }

        override fun onLost(network: Network) {
            if (active != null && active != network) return
            active = null
            if (!hasUsableNetwork()) report(false, force = true)
        }

        override fun onUnavailable() {
            active = null
            if (!hasUsableNetwork()) report(false, force = true)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
            active = network
            // Capability callbacks fire often; only a change from offline matters here.
            report(true)
        }
    }

    fun start() {
        runCatching { manager?.registerDefaultNetworkCallback(callback) }
    }
}
