package com.pvolkov.imsforpixel.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.NetworkInterface

sealed interface AdbEndpoint {
    data class Connect(val port: Int) : AdbEndpoint
    data object ConnectLost : AdbEndpoint
    data class Pairing(val port: Int) : AdbEndpoint
    data object PairingLost : AdbEndpoint
}

class AdbDiscovery(context: Context) {

    private val nsdManager: NsdManager? =
        context.applicationContext.getSystemService(NsdManager::class.java)

    fun discover(): Flow<AdbEndpoint> = callbackFlow {
        val manager = nsdManager
        if (manager == null) {
            close()
            return@callbackFlow
        }

        val lock = Any()
        var closed = false
        var isResolving = false
        val resolveQueue = ArrayDeque<Pair<NsdServiceInfo, (Int) -> Unit>>()
        val serviceInfoCallbacks = mutableMapOf<String, Any>()

        fun drainResolveQueue() {
            val next = synchronized(lock) {
                if (closed || isResolving) return
                val item = resolveQueue.removeFirstOrNull() ?: return
                isResolving = true
                item
            }
            val (serviceInfo, onPortResolved) = next
            @Suppress("DEPRECATION")
            try {
                manager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) {
                            Log.e(TAG, "Resolve failed for ${info?.serviceType}: $errorCode")
                            synchronized(lock) { isResolving = false }
                            drainResolveQueue()
                        }

                        override fun onServiceResolved(info: NsdServiceInfo) {
                            if (info.port in 1..65535 && isLocalService(info)) {
                                onPortResolved(info.port)
                            }
                            synchronized(lock) { isResolving = false }
                            drainResolveQueue()
                        }
                    },
                )
            } catch (e: Exception) {
                Log.e(TAG, "resolveService threw for ${serviceInfo.serviceType}", e)
                synchronized(lock) { isResolving = false }
                drainResolveQueue()
            }
        }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        fun registerInfoCallback(
            serviceInfo: NsdServiceInfo,
            onPortResolved: (Int) -> Unit,
            onServiceLost: () -> Unit,
        ) {
            val key = "${serviceInfo.serviceType}|${serviceInfo.serviceName}"
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.e(TAG, "ServiceInfoCallback registration failed for $key: $errorCode")
                    synchronized(lock) { serviceInfoCallbacks.remove(key) }
                }

                override fun onServiceUpdated(info: NsdServiceInfo) {
                    if (info.port in 1..65535 && isLocalService(info)) {
                        onPortResolved(info.port)
                    }
                }

                override fun onServiceLost() {
                    onServiceLost()
                }

                override fun onServiceInfoCallbackUnregistered() {
                    synchronized(lock) { serviceInfoCallbacks.remove(key) }
                }
            }
            val old = synchronized(lock) {
                if (closed) return
                serviceInfoCallbacks.put(key, cb)
            }
            if (old != null) {
                runCatching {
                    manager.unregisterServiceInfoCallback(old as NsdManager.ServiceInfoCallback)
                }
            }
            runCatching {
                manager.registerServiceInfoCallback(serviceInfo, { it.run() }, cb)
            }.onFailure {
                Log.e(TAG, "registerServiceInfoCallback failed for $key", it)
                synchronized(lock) { serviceInfoCallbacks.remove(key) }
            }
        }

        fun createListener(
            serviceTypeMatch: String,
            onPortResolved: (Int) -> Unit,
            onServiceLost: () -> Unit,
        ) = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String?, errorCode: Int) {
                Log.e(TAG, "Start discovery failed for $type: $errorCode")
            }

            override fun onStopDiscoveryFailed(type: String?, errorCode: Int) {
                Log.e(TAG, "Stop discovery failed for $type: $errorCode")
            }

            override fun onDiscoveryStarted(type: String?) = Unit
            override fun onDiscoveryStopped(type: String?) = Unit

            override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
                if (serviceInfo?.serviceType?.contains(serviceTypeMatch) == true) {
                    onServiceLost()
                }
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains(serviceTypeMatch)) return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    registerInfoCallback(serviceInfo, onPortResolved, onServiceLost)
                } else {
                    synchronized(lock) {
                        if (closed) return
                        resolveQueue.addLast(serviceInfo to onPortResolved)
                    }
                    drainResolveQueue()
                }
            }
        }

        val connectListener = createListener(
            serviceTypeMatch = MATCH_CONNECT,
            onPortResolved = { port -> trySend(AdbEndpoint.Connect(port)) },
            onServiceLost = { trySend(AdbEndpoint.ConnectLost) },
        )
        val pairingListener = createListener(
            serviceTypeMatch = MATCH_PAIRING,
            onPortResolved = { port -> trySend(AdbEndpoint.Pairing(port)) },
            onServiceLost = { trySend(AdbEndpoint.PairingLost) },
        )

        runCatching {
            manager.discoverServices(SERVICE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener)
        }.onFailure { Log.e(TAG, "Failed to start connect discovery", it) }
        runCatching {
            manager.discoverServices(SERVICE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener)
        }.onFailure { Log.e(TAG, "Failed to start pairing discovery", it) }

        awaitClose {
            val callbacksToUnregister = synchronized(lock) {
                closed = true
                resolveQueue.clear()
                serviceInfoCallbacks.values.toList().also { serviceInfoCallbacks.clear() }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                callbacksToUnregister.forEach { cb ->
                    runCatching {
                        manager.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback)
                    }
                }
            }
            runCatching { manager.stopServiceDiscovery(connectListener) }
            runCatching { manager.stopServiceDiscovery(pairingListener) }
        }
    }

    suspend fun awaitPairingPort(timeoutMs: Long = 8_000): Int? {
        return withTimeoutOrNull(timeoutMs) {
            (discover().first { it is AdbEndpoint.Pairing } as AdbEndpoint.Pairing).port
        }
    }

    suspend fun awaitConnectPort(timeoutMs: Long = 20_000): Int? {
        return withTimeoutOrNull(timeoutMs) {
            (discover().first { it is AdbEndpoint.Connect } as AdbEndpoint.Connect).port
        }
    }

    private fun isLocalService(info: NsdServiceInfo): Boolean {
        val serviceAddresses: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }
        if (serviceAddresses.isEmpty()) return true
        if (serviceAddresses.any { it.isLoopbackAddress }) return true

        val localBytes = localHostAddressBytes()
        if (localBytes.isEmpty()) return true
        return serviceAddresses.any { addr ->
            val bytes = addr.address
            localBytes.any { local -> local.contentEquals(bytes) }
        }
    }

    private fun localHostAddressBytes(): List<ByteArray> {
        return try {
            val result = mutableListOf<ByteArray>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    result += addrs.nextElement().address
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val TAG = "AdbDiscovery"
        private const val SERVICE_CONNECT = "_adb-tls-connect._tcp"
        private const val SERVICE_PAIRING = "_adb-tls-pairing._tcp"
        private const val MATCH_CONNECT = "adb-tls-connect"
        private const val MATCH_PAIRING = "adb-tls-pairing"
    }
}
