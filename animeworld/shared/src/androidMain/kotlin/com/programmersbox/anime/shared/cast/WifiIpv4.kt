package com.programmersbox.anime.shared.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import java.net.Inet4Address

/**
 * IPv4 of a Wi-Fi or Ethernet network that is not a VPN; null otherwise (the Chromecast cannot reach us).
 * Looks past the active network, which is the VPN when one is up.
 */
@Suppress("DEPRECATION") // allNetworks: the callback-based replacement can't answer synchronously.
fun wifiIpv4(context: Context): String? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    return cm.allNetworks.firstNotNullOfOrNull { network ->
        val caps = cm.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
        val local = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        if (!local || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstNotNullOfOrNull null
        cm.getLinkProperties(network)?.ipv4()
    }
}

/** The address of this device in the network. */
fun LinkProperties.ipv4(): String? = linkAddresses
    .map { it.address }
    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
    ?.hostAddress
