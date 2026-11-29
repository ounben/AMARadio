package com.ounben.amaradio.cast.fcast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetAddress
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class FCastDiscovery(context: Context) {

    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? = runCatching {
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }.onFailure {
        Log.w(TAG, "Failed to obtain NsdManager", it)
    }.getOrNull()
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    private val _discoveredDevices = MutableStateFlow<List<FCastDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<FCastDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val devicesByServiceName = ConcurrentHashMap<String, FCastDevice>()
    private val activeServiceCallbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()

    // Legacy API < 34 serialized resolve queue (NsdManager.resolveService fails if called concurrently)
    private val resolveLock = Any()
    private val pendingResolves = ArrayDeque<NsdServiceInfo>()
    private var resolveInFlight = false

    @Volatile
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null

    fun startDiscovery() {
        val manager = nsdManager ?: run {
            Log.w(TAG, "NsdManager not available")
            return
        }
        synchronized(this) {
            if (discoveryListener != null) {
                Log.d(TAG, "Discovery already running")
                return
            }
            acquireMulticastLock()
            devicesByServiceName.clear()
            _discoveredDevices.value = emptyList()

            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    try {
                        Log.d(TAG, "FCast mDNS discovery started for $serviceType")
                        _isScanning.value = true
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onDiscoveryStarted", e)
                    }
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    try {
                        Log.d(TAG, "FCast service found: ${serviceInfo.serviceName} (${serviceInfo.serviceType})")
                        resolveDiscoveredService(serviceInfo)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onServiceFound", e)
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    try {
                        val name = serviceInfo.serviceName?.takeIf { it.isNotBlank() } ?: return
                        Log.d(TAG, "FCast service lost: $name")
                        devicesByServiceName.remove(name)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            activeServiceCallbacks.remove(name)?.let { cb ->
                                try {
                                    manager.unregisterServiceInfoCallback(cb)
                                } catch (_: Exception) {}
                            }
                        }
                        publishDevices()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onServiceLost", e)
                    }
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    try {
                        Log.d(TAG, "FCast mDNS discovery stopped")
                        _isScanning.value = false
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onDiscoveryStopped", e)
                    }
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    try {
                        Log.e(TAG, "FCast discovery start failed: errorCode=$errorCode")
                        _isScanning.value = false
                        stopDiscovery()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onStartDiscoveryFailed", e)
                    }
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    try {
                        Log.e(TAG, "FCast discovery stop failed: errorCode=$errorCode")
                        _isScanning.value = false
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onStopDiscoveryFailed", e)
                    }
                }
            }
            discoveryListener = listener
            try {
                manager.discoverServices(
                    FCastProtocol.MDNS_SERVICE_TYPE,
                    NsdManager.PROTOCOL_DNS_SD,
                    listener
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start NsdManager discovery", e)
                discoveryListener = null
                _isScanning.value = false
                releaseMulticastLock()
            }
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        synchronized(this) {
            val listener = discoveryListener
            discoveryListener = null
            if (listener != null && manager != null) {
                try {
                    manager.stopServiceDiscovery(listener)
                } catch (e: Exception) {
                    Log.w(TAG, "Error stopping NSD discovery", e)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && manager != null) {
                activeServiceCallbacks.values.forEach { cb ->
                    try {
                        manager.unregisterServiceInfoCallback(cb)
                    } catch (_: Exception) {}
                }
                activeServiceCallbacks.clear()
            }
            synchronized(resolveLock) {
                pendingResolves.clear()
                resolveInFlight = false
            }
            _isScanning.value = false
            releaseMulticastLock()
        }
    }

    private fun resolveDiscoveredService(serviceInfo: NsdServiceInfo) {
        val manager = nsdManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val name = serviceInfo.serviceName?.takeIf { it.isNotBlank() } ?: return
            if (activeServiceCallbacks.containsKey(name)) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    try {
                        Log.w(TAG, "ServiceInfoCallback registration failed for $name: $errorCode")
                        activeServiceCallbacks.remove(name)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onServiceInfoCallbackRegistrationFailed", e)
                    }
                }

                override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                    try {
                        val host = pickPreferredHostAddress(updatedInfo.hostAddresses) ?: return
                        val port = updatedInfo.port.takeIf { it > 0 } ?: FCastProtocol.DEFAULT_PORT
                        val resolvedName = updatedInfo.serviceName?.takeIf { it.isNotBlank() } ?: name
                        val device = FCastDevice(
                            id = "$host:$port",
                            name = resolvedName.ifBlank { host },
                            host = host,
                            port = port
                        )
                        devicesByServiceName[resolvedName] = device
                        publishDevices()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onServiceUpdated for $name", e)
                    }
                }

                override fun onServiceLost() {
                    try {
                        devicesByServiceName.remove(name)
                        publishDevices()
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in ServiceInfoCallback.onServiceLost for $name", e)
                    }
                }

                override fun onServiceInfoCallbackUnregistered() {
                    try {
                        activeServiceCallbacks.remove(name)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in onServiceInfoCallbackUnregistered for $name", e)
                    }
                }
            }
            activeServiceCallbacks[name] = callback
            try {
                manager.registerServiceInfoCallback(serviceInfo, callbackExecutor, callback)
            } catch (e: Exception) {
                Log.e(TAG, "registerServiceInfoCallback failed for $name", e)
                activeServiceCallbacks.remove(name)
            }
        } else {
            synchronized(resolveLock) {
                pendingResolves.addLast(serviceInfo)
                if (!resolveInFlight) {
                    resolveNextLegacy()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNextLegacy() {
        val manager = nsdManager ?: return
        val next = synchronized(resolveLock) {
            if (pendingResolves.isEmpty()) {
                resolveInFlight = false
                return
            }
            resolveInFlight = true
            pendingResolves.removeFirst()
        }
        try {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    try {
                        Log.w(TAG, "Legacy resolve failed for ${serviceInfo.serviceName}: $errorCode")
                    } catch (_: Exception) {
                    } finally {
                        resolveNextLegacy()
                    }
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    try {
                        val host = resolved.host?.hostAddress
                        val port = resolved.port.takeIf { it > 0 } ?: FCastProtocol.DEFAULT_PORT
                        if (!host.isNullOrBlank()) {
                            val key = resolved.serviceName?.takeIf { it.isNotBlank() }
                                ?: next.serviceName?.takeIf { it.isNotBlank() }
                                ?: host
                            val device = FCastDevice(
                                id = "$host:$port",
                                name = key,
                                host = host,
                                port = port
                            )
                            devicesByServiceName[key] = device
                            publishDevices()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Error in legacy onServiceResolved", e)
                    } finally {
                        resolveNextLegacy()
                    }
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Legacy resolveService threw", e)
            resolveNextLegacy()
        }
    }

    private fun pickPreferredHostAddress(addresses: List<InetAddress>?): String? {
        return try {
            if (addresses.isNullOrEmpty()) return null
            val ipv4 = addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            val nonLinkLocal = addresses.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            (ipv4 ?: nonLinkLocal ?: addresses.first()).hostAddress?.substringBefore('%')
        } catch (e: Exception) {
            Log.w(TAG, "Failed to pick host address", e)
            null
        }
    }

    private fun publishDevices() {
        try {
            val deduped = devicesByServiceName.values
                .distinctBy { it.endpoint }
                .sortedBy { it.name.lowercase() }
            _discoveredDevices.value = deduped
        } catch (e: Exception) {
            Log.w(TAG, "Failed to publish discovered devices", e)
        }
    }

    private fun acquireMulticastLock() {
        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            if (multicastLock == null) {
                multicastLock = wm.createMulticastLock("amaradio_fcast_discovery").apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
                Log.d(TAG, "FCast MulticastLock acquired")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire FCast MulticastLock", e)
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
                Log.d(TAG, "FCast MulticastLock released")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release FCast MulticastLock", e)
        }
    }

    companion object {
        private const val TAG = "ama_fcast_discovery"
    }
}
