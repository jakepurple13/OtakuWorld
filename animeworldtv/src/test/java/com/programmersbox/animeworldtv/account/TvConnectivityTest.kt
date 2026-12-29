package com.programmersbox.animeworldtv.account

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.test.core.app.ApplicationProvider
import dev.jordond.connectivity.Connectivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvConnectivityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    private fun network(transport: Int, isMetered: Boolean) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(transport)
        if (!isMetered) shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val type = if (transport == NetworkCapabilities.TRANSPORT_ETHERNET) ConnectivityManager.TYPE_ETHERNET else ConnectivityManager.TYPE_WIFI
        shadowOf(manager).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, NetworkInfo.State.CONNECTED))
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
    }

    @Test
    fun works_on_ethernet() {
        // The library of the phone's monitor says that every network but Wi-Fi is metered
        network(NetworkCapabilities.TRANSPORT_ETHERNET, isMetered = false)
        assertEquals(Connectivity.Status.Connected(metered = false), TvConnectivity(context).isOnline.value)
    }

    @Test
    fun internet_comes_back_on_the_same_network() {
        network(NetworkCapabilities.TRANSPORT_ETHERNET, isMetered = false)
        val connectivity = TvConnectivity(context)
        val callback = shadowOf(manager).networkCallbacks.single()
        var restored = 0
        val scope = CoroutineScope(Dispatchers.Unconfined)
        connectivity.restored.onEach { restored++ }.launchIn(scope)
        fun hears(vararg capabilities: Int) {
            val now = ShadowNetworkCapabilities.newInstance()
            capabilities.forEach { shadowOf(now).addCapability(it) }
            callback.onCapabilitiesChanged(manager.activeNetwork!!, now)
        }
        // Without the internet a project at home still works
        hears(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        assertEquals(Connectivity.Status.Connected(metered = false), connectivity.isOnline.value)
        assertEquals(0, restored)
        hears(NetworkCapabilities.NET_CAPABILITY_NOT_METERED, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertEquals(1, restored)
        // Signal strength and the like
        hears(NetworkCapabilities.NET_CAPABILITY_NOT_METERED, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertEquals(1, restored)
        scope.cancel()
    }

    @Test
    fun wifi_as_android_says() {
        network(NetworkCapabilities.TRANSPORT_WIFI, isMetered = false)
        assertEquals(Connectivity.Status.Connected(metered = false), TvConnectivity(context).isOnline.value)
        network(NetworkCapabilities.TRANSPORT_WIFI, isMetered = true)
        assertEquals(Connectivity.Status.Connected(metered = true), TvConnectivity(context).isOnline.value)
    }

    @Test
    fun a_network_that_comes_and_goes() {
        shadowOf(manager).setActiveNetworkInfo(null)
        val online = TvConnectivity(context).isOnline
        assertEquals(Connectivity.Status.Disconnected, online.value)
        val callback = shadowOf(manager).networkCallbacks.single()
        network(NetworkCapabilities.TRANSPORT_ETHERNET, isMetered = false)
        val network = manager.activeNetwork!!
        callback.onCapabilitiesChanged(network, manager.getNetworkCapabilities(network)!!)
        assertEquals(Connectivity.Status.Connected(metered = false), online.value)
        callback.onLost(network)
        assertEquals(Connectivity.Status.Disconnected, online.value)
    }
}
