package id.veltrix.app.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import id.veltrix.app.api.Peer
import id.veltrix.app.core.AppLog
import java.net.Inet4Address

private const val TYPE = "_veltrix._tcp."

/** NSD/mDNS discovery and registration. Callbacks are delivered on the main thread. */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var browse: NsdManager.DiscoveryListener? = null
    private var registration: NsdManager.RegistrationListener? = null
    private val found = LinkedHashMap<String, Peer>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun register(name: String, port: Int) {
        unregister()
        val info = NsdServiceInfo().apply { serviceName = name; serviceType = TYPE; setPort(port) }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) { AppLog.add("NSD registration failed $code") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        registration = listener
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun unregister() {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
    }

    fun start(onPeers: (List<Peer>) -> Unit) {
        stop()
        found.clear()
        onPeers(emptyList())
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) { AppLog.add("NSD discovery failed $code") }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { main.post { pending.add(info); resolveNext(onPeers) } }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post { if (found.remove(info.serviceName) != null) onPeers(found.values.toList()) }
            }
        }
        browse = listener
        nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    /** Android resolves only one service at a time. */
    @Suppress("DEPRECATION")
    private fun resolveNext(onPeers: (List<Peer>) -> Unit) {
        if (resolving || browse == null) return
        val next = pending.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(i: NsdServiceInfo, code: Int) { main.post { resolving = false; resolveNext(onPeers) } }
            override fun onServiceResolved(i: NsdServiceInfo) {
                main.post {
                    resolving = false
                    val host = i.host
                    if (browse != null && host is Inet4Address) {
                        found[i.serviceName] = Peer(i.serviceName, i.serviceName, host.hostAddress!!, i.port)
                        onPeers(found.values.toList())
                    }
                    resolveNext(onPeers)
                }
            }
        })
    }

    fun stop() {
        browse?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        browse = null
        pending.clear()
        // A resolve still in flight may never call back; it must not block the next search.
        resolving = false
    }
}
