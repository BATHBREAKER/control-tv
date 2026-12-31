package com.controltv.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.controltv.core.Brand
import com.controltv.core.Identity
import com.controltv.core.LgTv
import com.controltv.core.SamsungTv
import com.controltv.core.TvInfo
import com.controltv.core.TvTls
import com.controltv.core.VidaaTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Encuentra los televisores de la red por dos caminos a la vez: el anuncio mDNS de los Android TV y, para los demás y
 * los routers que lo bloquean, preguntando a cada dirección de la red local.
 */
class Finder(context: Context, private val identity: Identity) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun hasLocalNetwork() = localAddress() != null

    /** Una búsqueda completa: emite cada TV a medida que aparece y termina sola. */
    fun search(): Flow<TvInfo> = channelFlow {
        val asked = ConcurrentHashMap.newKeySet<String>()
        suspend fun ask(host: String, port: Int = TvTls.PAIRING_PORT) {
            val way = ways.getValue(port)
            if (!asked.add("$host $way")) return
            // Un TV ocupado puede fallar una vez.
            repeat(2) { identify(host, way)?.let { send(it); return } }
        }
        coroutineScope {
            launch { withTimeoutOrNull(SEARCH_MS) { announced { launch { ask(it) } } } }
            launch {
                val gate = Semaphore(PROBES)
                // Una vuelta por puerto: los Android TV aparecen tan rápido como siempre.
                for (port in ways.keys) neighbours().forEach { host -> launch(probes) { if (gate.withPermit { answers(host, port) }) ask(host, port) } }
            }
        }
    }.flowOn(Dispatchers.IO)

    /** Averigua qué televisor hay en [host]; null si no hay ninguno conocido. */
    fun identify(host: String): TvInfo? = Brand.entries.firstNotNullOfOrNull { identify(host, it) }

    private fun identify(host: String, brand: Brand): TvInfo? = when (brand) {
        Brand.ANDROID -> runCatching { TvTls.identify(host, identity) }.getOrNull()
        Brand.LG -> LgTv.identify(host, identity)
        Brand.SAMSUNG -> SamsungTv.identify(host)
        // Un Hisense o Riviera con Android TV podría atender también aquí: ese se maneja mejor como Android TV.
        Brand.INFRARED, Brand.BLUETOOTH -> null
        Brand.VIDAA -> if (answers(host, TvTls.PAIRING_PORT)) null else VidaaTv.identify(host, identity)
    }

    private suspend fun announced(onHost: (String) -> Unit) {
        val pending = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) { pending.trySend(service) }
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
        }
        runCatching { nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { return }
        try {
            // Android solo resuelve un servicio a la vez.
            for (service in pending) withTimeoutOrNull(3000) { resolve(service) }?.let(onHost)
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
    }

    private suspend fun resolve(service: NsdServiceInfo): String? {
        val result = Channel<String?>(1)
        @Suppress("DEPRECATION")
        nsd.resolveService(service, object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                result.trySend((info.host as? Inet4Address)?.hostAddress)
            }
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) { result.trySend(null) }
        })
        return result.receive()
    }

    private fun answers(host: String, port: Int) = runCatching {
        Socket().use { it.connect(InetSocketAddress(host, port), 600) }
    }.isSuccess

    private fun neighbours(): List<String> {
        val own = localAddress() ?: return emptyList()
        val prefix = own.substringBeforeLast('.')
        return (1..254).map { "$prefix.$it" }.filter { it != own }
    }

    private fun localAddress(): String? {
        @Suppress("DEPRECATION")
        for (network in connectivity.allNetworks) {
            val caps = connectivity.getNetworkCapabilities(network) ?: continue
            val local = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!local || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            connectivity.getLinkProperties(network)?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address && it.address.isSiteLocalAddress }
                ?.let { return it.address.hostAddress }
        }
        return null
    }

    private companion object {
        const val SEARCH_MS = 8000L
        const val PROBES = 128
        val probes = Dispatchers.IO.limitedParallelism(PROBES)
        /** Qué marca atiende en cada puerto, en el orden en que se prueban. */
        val ways = linkedMapOf(TvTls.PAIRING_PORT to Brand.ANDROID, 3001 to Brand.LG, 8001 to Brand.SAMSUNG, 3000 to Brand.LG, VidaaTv.PORT to Brand.VIDAA)
    }
}
