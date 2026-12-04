package com.programmersbox.kmpuiviews.presentation.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.TabSwitch

private const val NavMotionKey = "otaku.navMotion"

/** The transition a screen asks for, set through entry metadata with [navMotion]. */
enum class NavMotionKind { CoverDive, SheetRise, ContainerTransform, SlideUp }

fun navMotion(kind: NavMotionKind): Map<String, Any> = mapOf(NavMotionKey to kind)

fun Scene<*>.navMotionKind(): NavMotionKind? = metadata[NavMotionKey] as? NavMotionKind

enum class TabAxis { Horizontal, Vertical }

/** How top-level tabs are laid out: the [axis] they slide on and each key's [order] rank, null when it is not a tab. */
class TabMotion(val axis: TabAxis, val order: (NavKey) -> Int?)

val LocalTabMotion: ProvidableCompositionLocal<TabMotion?> = staticCompositionLocalOf { null }

/** Recent first, Settings last, every other tab in between. */
val AndroidTabOrder: (NavKey) -> Int? = { key ->
    when (key) {
        Screen.RecentScreen -> 0
        Screen.Settings -> 2
        Screen.OnboardingScreen -> null
        else -> 1
    }
}

/** Ranks each key by its position in [keys], top to bottom on a rail; null for a key not in it. */
fun listTabOrder(keys: List<NavKey>): (NavKey) -> Int? = { key -> keys.indexOf(key).takeIf { it >= 0 } }

/**
 * +1 when the switch moves toward a higher rank, -1 toward a lower one. Equal ranks give +1, or -1 when [isPop], so back
 * between two middle tabs reverses.
 */
fun tabDirection(switch: TabSwitch?, order: ((NavKey) -> Int?)?, isPop: Boolean = false): Int? {
    if (switch == null || order == null) return null
    val from = order(switch.from) ?: return null
    val to = order(switch.to) ?: return null
    return when {
        to > from -> 1
        to < from -> -1
        isPop -> -1
        else -> 1
    }
}

sealed interface NavMotion {
    data class Pager(val direction: Int) : NavMotion
    data class Of(val kind: NavMotionKind) : NavMotion
    data object Default : NavMotion
}

/**
 * The motion for a change of scene. [topChanged] false means the top entry stayed and only the scene was re-picked
 * (resize, fold, rotation), so neither the pager nor the entering kind replays.
 */
fun selectMotion(
    tabDirection: Int?,
    isPop: Boolean,
    entering: NavMotionKind?,
    leaving: NavMotionKind?,
    topChanged: Boolean = true,
): NavMotion {
    if (!topChanged) return NavMotion.Default
    if (tabDirection != null) return NavMotion.Pager(tabDirection)
    val kind = if (isPop) leaving else entering
    return if (kind != null) NavMotion.Of(kind) else NavMotion.Default
}
