package com.programmersbox.animeworldtv.account

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.test.core.app.ApplicationProvider
import dev.jordond.connectivity.Connectivity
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
