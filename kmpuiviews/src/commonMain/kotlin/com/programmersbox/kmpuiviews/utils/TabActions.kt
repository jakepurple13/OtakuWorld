package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey

/**
 * An app-provided entry in the desktop right-click menu, shown after the open entries and a divider.
 * [leadingIcon], when given, is drawn before [label].
 */
data class TabMenuEntry(
    val label: String,
    val onClick: () -> Unit,
    val leadingIcon: (@Composable () -> Unit)? = null,
)

/**
 * Opens things in desktop tabs. Provided per tab by the desktop tab shell; null everywhere else,
 * so Android and iOS never see it.
 */
interface TabActions {
    /**
     * Adds open-in-tab gestures to an element that runs [onOpen] when clicked: modifier-click and
     * middle-click open a new tab, right-click shows a menu. [onMore], when given, adds a "More…" entry.
     * [item], the title this opens, lets the menu offer tabs already showing it. [extra] entries follow the open
     * entries after a divider; with none the menu has no divider.
     */
    @Composable
    fun Modifier.target(onOpen: () -> Unit, onMore: (() -> Unit)?, item: SharedItemKey?, extra: List<TabMenuEntry>): Modifier
}

val LocalTabActions = staticCompositionLocalOf<TabActions?> { null }

/**
 * Lets this element open in a new tab on desktop. Returns this modifier unchanged without [LocalTabActions].
 * [item], the title this opens, lets the menu offer tabs already showing it. [extra] adds app entries to the menu.
 */
@Composable
fun Modifier.tabTarget(
    onOpen: () -> Unit,
    onMore: (() -> Unit)? = null,
    item: SharedItemKey? = null,
    extra: List<TabMenuEntry> = emptyList(),
): Modifier {
    val actions = LocalTabActions.current ?: return this
    return with(actions) { target(onOpen, onMore, item, extra) }
}
