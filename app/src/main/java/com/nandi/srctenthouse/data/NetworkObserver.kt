package com.nandi.srctenthouse.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn

object NetworkObserver {
    private const val TAG = "NetworkObserver"
    private const val STOP_TIMEOUT_MILLIS = 5_000L

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var sharedOnlineFlow: Flow<Boolean>? = null

    fun isOnlineFlow(context: Context): Flow<Boolean> {
        sharedOnlineFlow?.let { return it }
        return synchronized(this) {
            sharedOnlineFlow ?: run {
                val appContext = context.applicationContext
                val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                    as ConnectivityManager
                coldOnlineFlow(connectivityManager)
                    .conflate()
                    .distinctUntilChanged()
                    .shareIn(
                        scope = applicationScope,
                        started = SharingStarted.WhileSubscribed(
                            stopTimeoutMillis = STOP_TIMEOUT_MILLIS
                        ),
                        replay = 1
                    )
                    .also { sharedOnlineFlow = it }
            }
        }
    }

    internal fun coldOnlineFlow(connectivityManager: ConnectivityManager): Flow<Boolean> = callbackFlow {
        fun hasValidatedInternet(capabilities: NetworkCapabilities?): Boolean =
            capabilities != null &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        fun currentState(): Boolean {
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            return hasValidatedInternet(connectivityManager.getNetworkCapabilities(activeNetwork))
        }

        fun emitState(online: Boolean) {
            if (trySend(online).isFailure) Log.w(TAG, "Couldn't emit connectivity state")
        }

        emitState(currentState())
        var registered = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            private val validatedNetworks = mutableSetOf<Network>()
            private var defaultNetwork: Network? = null

            override fun onAvailable(network: Network) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    synchronized(this) { defaultNetwork = network }
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val validated = hasValidatedInternet(capabilities)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    synchronized(this) { defaultNetwork = network }
                    emitState(validated)
                } else {
                    val online = synchronized(this) {
                        if (validated) validatedNetworks.add(network) else validatedNetworks.remove(network)
                        validatedNetworks.isNotEmpty()
                    }
                    emitState(online)
                }
            }

            override fun onLost(network: Network) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val lostDefaultNetwork = synchronized(this) {
                        if (defaultNetwork == network) {
                            defaultNetwork = null
                            true
                        } else false
                    }
                    if (lostDefaultNetwork) emitState(false)
                } else {
                    val online = synchronized(this) {
                        validatedNetworks.remove(network)
                        validatedNetworks.isNotEmpty()
                    }
                    emitState(online)
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                connectivityManager.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    .build()
                connectivityManager.registerNetworkCallback(request, callback)
            }
            registered = true
        } catch (error: Exception) {
            Log.w(TAG, "Couldn't register connectivity callback; using the current state snapshot", error)
        }

        awaitClose {
            if (registered) {
                try {
                    connectivityManager.unregisterNetworkCallback(callback)
                } catch (error: Throwable) {
                    Log.w(TAG, "Couldn't unregister connectivity callback", error)
                }
            }
        }
    }.conflate().distinctUntilChanged()
}
