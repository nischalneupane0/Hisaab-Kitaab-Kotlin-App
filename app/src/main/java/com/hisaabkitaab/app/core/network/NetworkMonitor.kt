package com.hisaabkitaab.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Only the current default network can change the published connection state. */
internal class DefaultNetworkState<N : Any> {
    private var current: N? = null
    private var usable = false
    private var blocked = false
    private val online = MutableStateFlow(false)
    val isOnline: StateFlow<Boolean> = online.asStateFlow()

    fun available(network: N) {
        if (network == current) return
        current = network
        blocked = false
        usable = false
        // Wait for capabilities before publishing a handoff to avoid a false offline flash.
    }

    fun capabilities(network: N, hasInternet: Boolean) {
        if (network != current) return
        usable = hasInternet
        online.value = usable && !blocked
    }

    fun blocked(network: N, isBlocked: Boolean) {
        if (network != current) return
        blocked = isBlocked
        online.value = usable && !blocked
    }

    fun lost(network: N) {
        if (network == current) reset()
    }

    fun reset() {
        current = null
        usable = false
        blocked = false
        online.value = false
    }
}

/** Activity-scoped. All state changes run on the main thread, including network callbacks. */
class NetworkMonitor(context: Context) {
    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val state = DefaultNetworkState<Network>()
    private var callback: ConnectivityManager.NetworkCallback? = null
    val isOnline = state.isOnline

    private fun NetworkCapabilities.hasUsableInternet(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED))

    fun start() {
        val manager = cm ?: return
        if (callback != null) return
        val observer = object : ConnectivityManager.NetworkCallback() {
            // Ignore callbacks queued before the activity stopped.
            private fun dispatch(update: () -> Unit) {
                if (Looper.myLooper() == main.looper) {
                    if (callback === this) update()
                } else {
                    main.post { if (callback === this) update() }
                }
            }

            override fun onAvailable(network: Network) = dispatch {
                state.available(network)
                // Android 7 doesn't guarantee an initial capabilities callback.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    state.capabilities(network, manager.getNetworkCapabilities(network)?.hasUsableInternet() == true)
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = dispatch {
                state.capabilities(network, caps.hasUsableInternet())
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = dispatch {
                state.blocked(network, blocked)
            }

            override fun onLost(network: Network) = dispatch {
                // activeNetwork can still point at the lost network here.
                state.lost(network)
            }

            override fun onUnavailable() = dispatch { state.reset() }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.registerDefaultNetworkCallback(observer, main)
            } else {
                manager.registerDefaultNetworkCallback(observer)
            }
            callback = observer
        } catch (_: RuntimeException) {
            // Some devices run out of callback slots. Retry while the activity is visible.
            main.postDelayed(retry, 1_000)
        }

        // Take one snapshot on foreground entry, before processing queued events.
        val active = manager.activeNetwork
        if (active == null) {
            state.reset()
        } else {
            state.available(active)
            state.capabilities(active, manager.getNetworkCapabilities(active)?.hasUsableInternet() == true)
        }
    }

    private val retry = Runnable { start() }

    fun stop() {
        main.removeCallbacks(retry)
        val observer = callback ?: return
        callback = null
        cm?.unregisterNetworkCallback(observer)
    }
}
