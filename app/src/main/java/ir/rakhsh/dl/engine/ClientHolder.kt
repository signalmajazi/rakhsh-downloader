package ir.rakhsh.dl.engine

import java.net.InetSocketAddress
import java.net.Proxy
import ir.rakhsh.dl.data.prefs.ProxyConfig
import ir.rakhsh.dl.data.prefs.ProxyType
import ir.rakhsh.dl.data.prefs.SettingsRepository
import ir.rakhsh.dl.util.ProxyBypass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.Credentials
import okhttp3.OkHttpClient

/**
 * Hands out an [OkHttpClient] that already carries the user's proxy settings.
 *
 * OkHttp cannot change a proxy on a live client, but `newBuilder()` shares the connection
 * pool and dispatcher, so rebuilding one on a settings change is cheap. The proxy is read
 * once at start-up and then kept in sync, so a download never blocks on DataStore.
 */
class ClientHolder(
    private val base: OkHttpClient,
    private val settings: SettingsRepository,
) {
    @Volatile
    private var proxy: ProxyConfig = ProxyConfig()

    @Volatile
    private var bypass: String = ""

    @Volatile
    private var client: OkHttpClient = base

    init {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            settings.settings.collect { current ->
                applyProxy(current.proxy)
                bypass = current.proxyBypass
            }
        }
        scope.launch {
            // Seed synchronously enough for the first download started immediately after launch.
            val first = settings.settings.first()
            applyProxy(first.proxy)
            bypass = first.proxyBypass
        }
    }

    private fun applyProxy(config: ProxyConfig) {
        if (config.key == proxy.key) return
        proxy = config
        client = if (!config.enabled) {
            base
        } else {
            val type = if (config.type == ProxyType.SOCKS) Proxy.Type.SOCKS else Proxy.Type.HTTP
            base.newBuilder()
                .proxy(Proxy(type, InetSocketAddress(config.host.trim(), config.port)))
                .apply {
                    if (config.type == ProxyType.HTTP && config.user.isNotBlank()) {
                        proxyAuthenticator { _, response ->
                            response.request.newBuilder()
                                .header(
                                    "Proxy-Authorization",
                                    Credentials.basic(config.user, config.password),
                                )
                                .build()
                        }
                    }
                }
                .build()
        }
    }

    fun get(): OkHttpClient = client

    /**
     * The right client for a host: the proxy one, unless the host is on the user's bypass
     * list. The bypass client is the untouched base, so it never dials the proxy.
     */
    fun forUrl(host: String?): OkHttpClient =
        if (ProxyBypass.matches(host, bypass)) base else client

    /**
     * Called when the phone switches network. Sockets opened on the old network are dead even
     * though they look open, so keep-alive entries are dropped; new requests dial fresh ones.
     */
    fun onNetworkChanged() {
        runCatching { client.connectionPool.evictAll() }
        runCatching { base.connectionPool.evictAll() }
    }
}
