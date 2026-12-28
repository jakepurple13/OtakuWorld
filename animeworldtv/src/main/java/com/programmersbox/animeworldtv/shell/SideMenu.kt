package com.programmersbox.animeworldtv.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.downloads.TvDownloads
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.ui.BEHIND_PANEL_BRIGHTNESS
import com.programmersbox.animeworldtv.ui.LocalTvFocusTracker
import com.programmersbox.animeworldtv.ui.PANEL_FADE_MILLIS
import com.programmersbox.animeworldtv.ui.TvFocusTracker
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.remoteClickable
import com.programmersbox.kmpuiviews.presentation.Screen

private const val WIDTH_MILLIS = 320
private const val COLOR_MILLIS = 300
private const val LABEL_MILLIS = 200
/** The keys that open the menu when focus is already on a closed icon. */
private val ReopenKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft)

private val MenuEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** What the side menu lists, in its order. Each [key] needs an entry in [tvNavGraph]. */
enum class TvDestination(val key: NavKey, val label: String, val icon: ImageVector) {
    Home(TvHome, "Home", Icons.Default.Home),
    Search(Screen.GlobalSearchScreen(), "Search", Icons.Default.Search),
    Browse(Screen.RecentScreen, "Browse", Icons.Default.Explore),
    Library(Screen.FavoriteScreen, "Library", Icons.Default.Favorite),
    Updates(Screen.NotificationScreen, "Updates", Icons.Default.Notifications),
    Downloads(TvDownloads, "Downloads", Icons.Default.Download),
    Settings(Screen.Settings, "Settings", Icons.Default.Settings),
}

/**
 * Whether the menu is open, and what had focus before it.
 *
 * While it is open focus can't leave it. While it is closed an icon has focus only until the page has something to focus,
 * so that something always has focus.
 */
@Stable
internal class SideMenuState(private val tracker: TvFocusTracker) {
    val current = FocusRequester()
    val isOpen get() = tracker.menuOpen
    val isBehindPanel get() = tracker.panelOpen
    val isBehindQuestion get() = tracker.isCovered
    val isCovered get() = tracker.pageCoversMenu
    var hasFocus = false
    private var opener: TvFocusTracker.Opener? = null

    /** Focuses the current destination. */
    fun open() {
        if (!hasFocus) opener = tracker.opener()
        tracker.menuOpen = true
        current.requestFocus()
    }

    /** For when focus is still on an icon and the user moves on in the menu. */
    fun reopen() {
        tracker.menuOpen = true
    }

    /** Lets the new page take focus. What had focus before is on the page that is leaving. */
    fun onPageChanged() {
        tracker.menuOpen = false
        opener = null
    }

    /** Closes the menu and focuses what had focus before it. False if that has nothing to focus now. */
    fun returnToPage(): Boolean {
        tracker.menuOpen = false
        return opener?.focus() == true
    }
}

@Composable
internal fun rememberSideMenuState(): SideMenuState {
    val tracker = LocalTvFocusTracker.current
    return remember(tracker) { SideMenuState(tracker) }
}

/** Icons at the left edge that open to labels over the page. The page does not move. */
@Composable
internal fun SideMenu(
    state: SideMenuState,
    current: TvDestination,
    visible: Boolean,
    onChoose: (TvDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The page's panel can't cover the menu, which is drawn over the page. Closed, it is only icons, so fading them
    // over the dimmed page looks the same.
    val brightness = animateFloatAsState(
        targetValue = if (state.isBehindPanel) BEHIND_PANEL_BRIGHTNESS else 1f,
        animationSpec = tween(PANEL_FADE_MILLIS),
        label = "menuBrightness",
    )
    AnimatedVisibility(
        visible = visible && !state.isCovered,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.graphicsLayer { alpha = brightness.value },
    ) {
        val open = state.isOpen
        val width = animateDpAsState(
            targetValue = if (open) TvSizes.RailOpen else TvSizes.RailClosed,
            animationSpec = tween(WIDTH_MILLIS, easing = MenuEasing),
            label = "menuWidth",
        )
        val color = animateColorAsState(
            targetValue = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (open) 1f else 0f),
            animationSpec = tween(COLOR_MILLIS),
            label = "menuColor",
        )
        val labelAlpha = animateFloatAsState(if (open) 1f else 0f, tween(LABEL_MILLIS), label = "menuLabels")
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxHeight()
                // Read while measuring, so opening lays out the menu again but recomposes nothing
                .layout { measurable, constraints ->
                    val widthPx = width.value.roundToPx()
                    val placeable = measurable.measure(constraints.copy(minWidth = widthPx, maxWidth = widthPx))
                    layout(widthPx, placeable.height) { placeable.place(0, 0) }
                }
                .clipToBounds()
                .drawBehind { drawRect(color.value) }
                .onFocusChanged { state.hasFocus = it.hasFocus }
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key in ReopenKeys) state.reopen()
                    false
                }
                .onKeyEvent {
                    it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight && state.returnToPage()
                }
                .focusProperties {
                    onEnter = {
                        when {
                            // It is still here while it fades out
                            !visible || state.isCovered -> cancelFocusChange()
                            requestedFocusDirection == FocusDirection.Left -> state.open()
                            // Otherwise nothing else had focus, such as when the app starts on a page that is loading.
                            // The menu stays closed, and the page takes focus once it can.
                        }
                    }
                    // A question can open by itself, and needs focus then
                    onExit = { if (state.isOpen && !state.isBehindQuestion) cancelFocusChange() }
                }
                .focusGroup()
                .padding(horizontal = 10.dp, vertical = TvSizes.SafeY),
        ) {
            TvDestination.entries.forEach { destination ->
                // At the bottom, apart from the others
                if (destination == TvDestination.Settings) Spacer(Modifier.weight(1f))
                SideMenuItem(
                    destination = destination,
                    isCurrent = destination == current,
                    labelAlpha = { labelAlpha.value },
                    onClick = { onChoose(destination) },
                    modifier = if (destination == current) Modifier.focusRequester(state.current) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun SideMenuItem(
    destination: TvDestination,
    isCurrent: Boolean,
    labelAlpha: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val contentColor = when {
        focused -> colors.inverseOnSurface
        isCurrent -> colors.secondary
        else -> colors.onSurface
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .then(if (focused) Modifier.background(colors.inverseSurface, CircleShape) else Modifier)
            .semantics { selected = isCurrent }
            .remoteClickable(interactions, onClick, onHold = null)
            .padding(horizontal = 12.dp)
            // The label keeps its width, so the opening menu uncovers it
            .wrapContentWidth(Alignment.Start, unbounded = true),
    ) {
        Icon(destination.icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
        Text(
            destination.label,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.graphicsLayer { alpha = labelAlpha() },
        )
    }
}
