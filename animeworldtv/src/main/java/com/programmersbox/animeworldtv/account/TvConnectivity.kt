package com.programmersbox.animeworldtv.account

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import dev.jordond.connectivity.Connectivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In place of the phone's. Its library takes everything but Wi-Fi for metered, so a TV with a cable would only look for changes
 * every few minutes. Here a network is metered if Android says so.
 */
class TvConnectivity(context: Context) : ConnectivityMonitor {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val _isOnline = MutableStateFlow(manager.activeNetwork?.let(manager::getNetworkCapabilities).status())
    override val isOnline: StateFlow<Connectivity.Status> = _isOnline.asStateFlow()

    private val _restored = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** When the internet comes back on a network that stayed. [isOnline] says nothing then, since a project can be at home. */
    val restored: SharedFlow<Unit> = _restored.asSharedFlow()

    init {
        // For as long as the app lives. Capabilities follow right after a network is available.
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var hasInternet = true

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                _isOnline.value = networkCapabilities.status()
                val had = hasInternet
                hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (hasInternet && !had) _restored.tryEmit(Unit)
            }

            override fun onLost(network: Network) {
                _isOnline.value = Connectivity.Status.Disconnected
            }
        })
    }
}

private fun NetworkCapabilities?.status(): Connectivity.Status =
    if (this == null) Connectivity.Status.Disconnected
    else Connectivity.Status.Connected(metered = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
