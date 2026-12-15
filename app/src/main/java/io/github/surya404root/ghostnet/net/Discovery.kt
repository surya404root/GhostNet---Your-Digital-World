package io.github.surya404root.ghostnet.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import io.github.surya404root.ghostnet.crypto.Codec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address

/**
 * Nearby-device discovery on the local network using mDNS / DNS-SD (Android NsdManager).
 * Discovery only tells us that a device is reachable; it never grants trust.
 */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val lock = Any()
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var localId = ""
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null

    private val _devices = MutableStateFlow<Map<String, NearbyDevice>>(emptyMap())
    val devices: StateFlow<Map<String, NearbyDevice>> = _devices.asStateFlow()

    fun start(peerId: String, displayName: String, listenPort: Int) {
        val manager = nsd ?: return
        localId = peerId
        val info = NsdServiceInfo().apply {
            serviceName = "gn-" + peerId.take(10)
            serviceType = SERVICE_TYPE
            setPort(listenPort)
            setAttribute("id", peerId)
            setAttribute("n", displayName.take(32))
            setAttribute("v", "1")
        }
        val reg = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        val disc = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceName.startsWith("gn-")) enqueue(serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _devices.update { it - serviceInfo.serviceName }
            }
        }
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, reg)
            registration = reg
        } catch (e: Exception) {
            registration = null
        }
        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, disc)
            discovery = disc
        } catch (e: Exception) {
            discovery = null
        }
    }

    fun stop() {
        val manager = nsd ?: return
        registration?.let { runCatching { manager.unregisterService(it) } }
        discovery?.let { runCatching { manager.stopServiceDiscovery(it) } }
        registration = null
        discovery = null
        synchronized(lock) {
            queue.clear()
            resolving = false
        }
        _devices.value = emptyMap()
    }

    private fun enqueue(info: NsdServiceInfo) {
        val startNow = synchronized(lock) {
            queue.addLast(info)
            if (resolving) false else {
                resolving = true
                true
            }
        }
        if (startNow) next()
    }

    @Suppress("DEPRECATION")
    private fun next() {
        val manager = nsd ?: return
        val info = synchronized(lock) {
            val i = queue.removeFirstOrNull()
            if (i == null) resolving = false
            i
        } ?: return
        try {
            manager.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    next()
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    handle(serviceInfo)
                    next()
                }
            })
        } catch (e: Exception) {
            next()
        }
    }

    @Suppress("DEPRECATION")
    private fun handle(info: NsdServiceInfo) {
        val address = info.host as? Inet4Address ?: return
        val host = address.hostAddress ?: return
        val attrs = info.attributes
        val id = attrs["id"]?.let { String(it, Charsets.UTF_8) } ?: return
        if (!Codec.isPeerId(id) || id == localId) return
        val name = Names.display(attrs["n"]?.let { String(it, Charsets.UTF_8) } ?: "")
        _devices.update { it + (info.serviceName to NearbyDevice(id, name, host, info.port)) }
    }

    companion object {
        const val SERVICE_TYPE = "_ghostnet._tcp."
    }
}
