package com.plainprint.app.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.plainprint.core.model.DiscoveredPrinter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Discovers IPP printers (_ipp._tcp, _ipps._tcp) and eSCL scanners (_uscan._tcp, _uscans._tcp)
 * on the local Wi-Fi using Android's NsdManager, merging entries that share the same IP
 * into unified DiscoveredPrinter objects.
 */
class NsdPrinterDiscovery(private val context: Context) {

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val serviceTypes = listOf(
        "_ipp._tcp.",
        "_ipps._tcp.",
        "_uscan._tcp.",
        "_uscans._tcp."
    )

    fun discover(): Flow<List<DiscoveredPrinter>> = callbackFlow {
        val multicastLock = wifiManager?.createMulticastLock("plainprint-mdns")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val printersByIp = ConcurrentHashMap<String, DiscoveredPrinter>()
        val resolveQueue = ArrayDeque<Pair<NsdServiceInfo, String>>()
        val queueLock = Any()
        var resolving = false
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        fun emitSnapshot() {
            trySend(printersByIp.values.sortedBy { it.name.lowercase() })
        }

        fun mergeService(info: NsdServiceInfo, serviceType: String) {
            val hostAddress = info.host?.hostAddress ?: return
            val ipKey = hostAddress.substringBefore("%")
            val port = info.port
            val txt = parseTxtAttributes(info)
            val rp = txt["rp"]?.trimStart('/')?.let { "/$it" }
            val rs = txt["rs"]?.trimStart('/')?.let { "/$it" }
            val ty = txt["ty"] ?: info.serviceName
            val uuid = txt["uuid"]
            val hostName = info.host?.hostName ?: ipKey

            val existing = printersByIp[ipKey]
            val base = existing ?: DiscoveredPrinter(
                id = uuid?.takeIf { it.isNotBlank() } ?: "mdns-$ipKey",
                name = ty.ifBlank { ipKey },
                host = hostName,
                ipAddress = ipKey,
                ippPort = 0,
                ippPath = "",
                model = ty.takeIf { it.isNotBlank() },
                uuid = uuid
            )

            val updated = when {
                serviceType.startsWith("_ipps._tcp") -> {
                    // Prefer plain IPP if already discovered, otherwise use IPPS
                    if (existing != null && existing.ippPort > 0 && !existing.ippUseTls) {
                        base
                    } else {
                        base.copy(
                            ippPort = port,
                            ippPath = rp ?: "/ipp/print",
                            ippUseTls = true,
                            name = base.name.ifBlank { ty },
                            model = base.model ?: ty.takeIf { it.isNotBlank() },
                            uuid = base.uuid ?: uuid
                        )
                    }
                }
                serviceType.startsWith("_ipp._tcp") -> base.copy(
                    ippPort = port,
                    ippPath = rp ?: "/ipp/print",
                    ippUseTls = false,
                    name = base.name.ifBlank { ty },
                    model = base.model ?: ty.takeIf { it.isNotBlank() },
                    uuid = base.uuid ?: uuid
                )
                serviceType.startsWith("_uscans._tcp") -> {
                    if (existing?.esclBaseUrl?.startsWith("http://") == true) {
                        base
                    } else {
                        val path = rs ?: "/eSCL"
                        base.copy(
                            esclBaseUrl = "https://$ipKey:$port$path",
                            name = base.name.ifBlank { ty },
                            model = base.model ?: ty.takeIf { it.isNotBlank() },
                            uuid = base.uuid ?: uuid
                        )
                    }
                }
                serviceType.startsWith("_uscan._tcp") -> {
                    val path = rs ?: "/eSCL"
                    base.copy(
                        esclBaseUrl = "http://$ipKey:$port$path",
                        name = base.name.ifBlank { ty },
                        model = base.model ?: ty.takeIf { it.isNotBlank() },
                        uuid = base.uuid ?: uuid
                    )
                }
                else -> base
            }

            printersByIp[ipKey] = updated
            emitSnapshot()
        }

        fun resolveNext() {
            val next = synchronized(queueLock) {
                if (resolving || resolveQueue.isEmpty()) return
                resolving = true
                resolveQueue.removeFirst()
            }
            val (serviceInfo, type) = next
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    synchronized(queueLock) { resolving = false }
                    resolveNext()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    mergeService(info, type)
                    synchronized(queueLock) { resolving = false }
                    resolveNext()
                }
            }
            runCatching {
                @Suppress("DEPRECATION")
                nsdManager.resolveService(serviceInfo, resolveListener)
            }.onFailure {
                synchronized(queueLock) { resolving = false }
                resolveNext()
            }
        }

        serviceTypes.forEach { type ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    synchronized(queueLock) {
                        resolveQueue.addLast(serviceInfo to type)
                    }
                    resolveNext()
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            }
            listeners.add(listener)
            runCatching {
                nsdManager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            }
        }

        awaitClose {
            listeners.forEach { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
            runCatching { multicastLock?.release() }
        }
    }

    private fun parseTxtAttributes(info: NsdServiceInfo): Map<String, String> {
        val raw = info.attributes ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        for ((key, value) in raw) {
            if (value != null) {
                map[key.lowercase()] = String(value, StandardCharsets.UTF_8)
            }
        }
        return map
    }
}
