package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages Android Network Service Discovery (NSD / mDNS) for zero-internet local Wi-Fi
 * discovery between Camera Phone (advertiser) and Controller Phone (scanner).
 */
class NsdDiscoveryManager(context: Context) {

    companion object {
        private const val TAG = "NsdDiscoveryManager"
        const val SERVICE_TYPE = "_dualcam._tcp."
        private const val SERVICE_PREFIX = "DualCam-"
    }

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val isResolving = AtomicBoolean(false)
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    private val _discoveredCameras = MutableStateFlow<List<DiscoveredCamera>>(emptyList())
    val discoveredCameras: StateFlow<List<DiscoveredCamera>> = _discoveredCameras.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _registeredServiceName = MutableStateFlow<String?>(null)
    val registeredServiceName: StateFlow<String?> = _registeredServiceName.asStateFlow()

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("DualCamMdnsLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    fun registerCameraService(port: Int, deviceLabel: String = Build.MODEL) {
        unregisterCameraService()
        acquireMulticastLock()

        val cleanLabel = deviceLabel.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Android" }.take(24)
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "$SERVICE_PREFIX$cleanLabel"
            serviceType = SERVICE_TYPE
            setPort(port)
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                _registeredServiceName.value = info.serviceName
                Log.i(TAG, "Registered mDNS service: ${info.serviceName} on port $port")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS registration failed: $errorCode")
                _registeredServiceName.value = null
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                _registeredServiceName.value = null
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS unregister failed: $errorCode")
            }
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.e(TAG, "Failed to register NSD service: ${it.message}")
        }
    }

    fun unregisterCameraService() {
        registrationListener?.let { listener ->
            runCatching { nsdManager.unregisterService(listener) }
        }
        registrationListener = null
        _registeredServiceName.value = null
        releaseMulticastLock()
    }

    fun startDiscovery() {
        stopDiscovery()
        acquireMulticastLock()
        _discoveredCameras.value = emptyList()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_dualcam")) return
                if (!service.serviceName.startsWith(SERVICE_PREFIX)) return
                enqueueResolve(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _discoveredCameras.value = _discoveredCameras.value.filterNot {
                    it.serviceName == service.serviceName
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Start discovery failed: $errorCode")
                _isScanning.value = false
                runCatching { nsdManager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.e(TAG, "discoverServices failed: ${it.message}")
            _isScanning.value = false
        }
    }

    fun stopDiscovery() {
        resolveQueue.clear()
        isResolving.set(false)
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        _isScanning.value = false
        releaseMulticastLock()
    }

    private fun enqueueResolve(service: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.hostAddresses.firstOrNull { addr ->
                        !addr.isLoopbackAddress && addr.hostAddress?.contains(':') == false
                    }?.hostAddress ?: serviceInfo.hostAddresses.firstOrNull()?.hostAddress
                    if (!host.isNullOrBlank() && serviceInfo.port > 0) {
                        addOrUpdateCamera(serviceInfo.serviceName, host, serviceInfo.port)
                    }
                    runCatching { nsdManager.unregisterServiceInfoCallback(this) }
                }

                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            runCatching {
                nsdManager.registerServiceInfoCallback(service, callbackExecutor, cb)
            }
        } else {
            resolveQueue.add(service)
            drainResolveQueueLegacy()
        }
    }

    @Suppress("DEPRECATION")
    private fun drainResolveQueueLegacy() {
        if (!isResolving.compareAndSet(false, true)) return
        val next = resolveQueue.poll() ?: run {
            isResolving.set(false)
            return
        }
        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                isResolving.set(false)
                drainResolveQueueLegacy()
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val host = serviceInfo.host?.hostAddress
                if (!host.isNullOrBlank() && serviceInfo.port > 0) {
                    addOrUpdateCamera(serviceInfo.serviceName, host, serviceInfo.port)
                }
                isResolving.set(false)
                drainResolveQueueLegacy()
            }
        }
        runCatching {
            nsdManager.resolveService(next, resolveListener)
        }.onFailure {
            isResolving.set(false)
            drainResolveQueueLegacy()
        }
    }

    private fun addOrUpdateCamera(serviceName: String, host: String, port: Int) {
        val label = serviceName.removePrefix(SERVICE_PREFIX).ifBlank { serviceName }
        val entry = DiscoveredCamera(
            serviceName = serviceName,
            host = host,
            port = port,
            deviceLabel = label
        )
        val current = _discoveredCameras.value.filterNot {
            it.serviceName == serviceName || (it.host == host && it.port == port)
        }
        _discoveredCameras.value = current + entry
    }
}
