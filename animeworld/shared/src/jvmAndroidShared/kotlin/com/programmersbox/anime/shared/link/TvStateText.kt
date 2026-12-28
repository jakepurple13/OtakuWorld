package com.programmersbox.anime.shared.link

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.runningReduce

/** Whether [tv] refused this device because it doesn't know it anymore. */
internal fun isUnknownTo(tv: LinkedTv, status: LinkStatus): Boolean =
    status is LinkStatus.Refused && status.tv?.deviceId == tv.deviceId && status.why == LinkRefusal.NotPaired

/** [network] is what the local network is called on this device. */
internal fun notReachable(network: String = "Wi-Fi") = "Not on this $network, or the app isn't open"

/** The line below the name of [tv]. A phone needs no [network] and no [explain]. */
internal fun stateText(
    tv: LinkedTv,
    status: LinkStatus,
    openTvs: List<LinkedTv>,
    network: String = "Wi-Fi",
    explain: LinkRefusal.() -> String = LinkRefusal::explainToPhone,
): String {
    val isAbout = status.tv?.deviceId == tv.deviceId
    return when {
        isAbout && status is LinkStatus.Connected -> "Open and connected"
        isAbout && status is LinkStatus.Connecting -> "Connecting…"
        isAbout && status is LinkStatus.Lost -> notReachable(network)
        isAbout && status is LinkStatus.Refused -> status.why.explain()
        openTvs.any { it.deviceId == tv.deviceId } -> "Open on this $network"
        else -> notReachable(network)
    }
}

/** Without the tries that follow each other while a TV can't be reached. */
internal fun Flow<LinkStatus>.calm(): Flow<LinkStatus> = runningReduce { shown, new ->
    val isTryingAgain = shown is LinkStatus.Lost && new is LinkStatus.Connecting && shown.tv.deviceId == new.tv.deviceId
    if (isTryingAgain) shown else new
}
