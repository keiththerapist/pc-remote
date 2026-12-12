package ru.home.pcremote.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

data class DiscoveredPc(
    val name: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
)

/** Ищет компьютеры PC Remote в домашней сети (mDNS). */
class DiscoveryManager(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var listener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var onFound: ((DiscoveredPc) -> Unit)? = null

    fun start(onFound: (DiscoveredPc) -> Unit): Boolean {
        stop()
        this.onFound = onFound
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.startsWith("_pcremote")) return
                resolveQueue.addLast(serviceInfo)
                resolveNext()
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                stop()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        listener = discovery
        return try {
            nsd.discoverServices("_pcremote._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery)
            true
        } catch (e: Exception) {
            listener = null
            false
        }
    }

    private fun resolveNext() {
        if (resolving) return
        val service = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        try {
            nsd.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    done()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (host != null) {
                        val fingerprint = info.attributes?.get("fp")?.toString(Charsets.UTF_8).orEmpty()
                        val name = info.attributes?.get("name")?.toString(Charsets.UTF_8)
                            ?: info.serviceName
                        onFound?.invoke(DiscoveredPc(name, host, info.port, fingerprint))
                    }
                    done()
                }
            })
        } catch (e: Exception) {
            done()
        }
    }

    private fun done() {
        resolving = false
        resolveNext()
    }

    fun stop() {
        listener?.let {
            try {
                nsd.stopServiceDiscovery(it)
            } catch (e: Exception) {
                // уже остановлено
            }
        }
        listener = null
        resolveQueue.clear()
        resolving = false
    }
}
