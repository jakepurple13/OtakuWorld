package com.programmersbox.kmpuiviews.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.rememberCursorPositionProvider
import com.programmersbox.kmpuiviews.presentation.quickactions.isMacOs
import com.programmersbox.kmpuiviews.utils.TabActions
import com.programmersbox.kmpuiviews.utils.TabMenuEntry
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.tabs_go_to_open_tab
import otakuworld.kmpuiviews.generated.resources.tabs_more
import otakuworld.kmpuiviews.generated.resources.tabs_open
import otakuworld.kmpuiviews.generated.resources.tabs_open_in_new_tab
import otakuworld.kmpuiviews.generated.resources.tabs_open_in_new_tab_and_switch
import otakuworld.kmpuiviews.generated.resources.tabs_open_in_new_window
import otakuworld.kmpuiviews.generated.resources.tabs_this_window
import otakuworld.kmpuiviews.generated.resources.tabs_window_n

/**
 * The mode a press asks for: ⌘ (Ctrl off macOS) opens in the background, adding ⇧ switches to it,
 * and a middle press opens in the background. Null means a plain press.
 */
fun modeFor(isMac: Boolean, meta: Boolean, ctrl: Boolean, shift: Boolean, button: PointerButton): TabOpenMode? =
    when (button) {
        PointerButton.Tertiary -> TabOpenMode.Background
        PointerButton.Primary -> {
            val primary = if (isMac) meta && !ctrl else ctrl && !meta
            when {
                !primary -> null
                shift -> TabOpenMode.Foreground
                else -> TabOpenMode.Background
            }
        }

        else -> null
    }

/** The mode a window-level press asks for: [modeFor] for the primary button only. Middle-click needs [TabActions.target]. */
fun windowClickMode(isMac: Boolean, meta: Boolean, ctrl: Boolean, shift: Boolean, button: PointerButton): TabOpenMode? =
    if (button == PointerButton.Primary) modeFor(isMac, meta, ctrl, shift, button) else null

/**
 * [TabActions] for one tab. Modifier-clicks arm [controller] so the element's own click opens a new tab;
 * right-click opens [Menu], which the tab shell composes once per tab.
 */
class DesktopTabActions(
    private val controller: TabsController,
    private val tabId: TabId,
    private val isMac: Boolean = isMacOs,
) : TabActions {

    private class MenuRequest(
        val origin: Rect?,
        val onOpen: () -> Unit,
        val onMore: (() -> Unit)?,
        val item: SharedItemKey?,
        val extra: List<TabMenuEntry>,
        /** Opened from the keyboard: shown at the element, not at the cursor. */
        val fromKeyboard: Boolean = false,
    )

    private var menu by mutableStateOf<MenuRequest?>(null)

    private class Bounds(var rect: Rect? = null)

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    override fun Modifier.target(
        onOpen: () -> Unit,
        onMore: (() -> Unit)?,
        item: SharedItemKey?,
        extra: List<TabMenuEntry>,
    ): Modifier {
        val currentOpen by rememberUpdatedState(onOpen)
        val currentMore by rememberUpdatedState(onMore)
        val currentItem by rememberUpdatedState(item)
        val currentExtra by rememberUpdatedState(extra)
        val bounds = remember { Bounds() }
        return this
            .onGloballyPositioned { bounds.rect = it.boundsInWindow() }
            // Shift+F10 or the context-menu key, with focus on or inside the element, opens the same menu. Only for targets
            // with app entries, so every other target keeps its keys as before.
            .onPreviewKeyEvent { event ->
                val opensMenu = currentExtra.isNotEmpty() && event.type == KeyEventType.KeyDown &&
                    ((event.key == Key.F10 && event.isShiftPressed) || event.key == ContextMenuKey)
                if (opensMenu) {
                    menu = MenuRequest(bounds.rect, currentOpen, currentMore, currentItem, currentExtra, fromKeyboard = true)
                }
                opensMenu
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        // Initial pass and not consumed: the element's own click still runs, and navigates.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        val button = event.button ?: continue
                        if (button == PointerButton.Secondary) {
                            menu = MenuRequest(bounds.rect, currentOpen, currentMore, currentItem, currentExtra)
                            continue
                        }
                        val mods = event.keyboardModifiers
                        val mode = modeFor(isMac, mods.isMetaPressed, mods.isCtrlPressed, mods.isShiftPressed, button)
                            ?: continue
                        val down = event.changes.first()
                        var moved = false
                        // Arm on the release, still in the Initial pass so before the element's own onClick.
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            if (change.pressed) continue
                            val inside = change.position.x in 0f..size.width.toFloat() &&
                                change.position.y in 0f..size.height.toFloat()
                            val click = isTabClick(
                                consumed = change.isConsumed,
                                inside = inside,
                                movedPastSlop = moved,
                                heldMillis = change.uptimeMillis - down.uptimeMillis,
                                longPressMillis = viewConfiguration.longPressTimeoutMillis,
                            )
                            if (click) {
                                controller.armClick(tabId, mode, bounds.rect)
                                // Clickables ignore the middle button, so open here.
                                if (button == PointerButton.Tertiary) currentOpen()
                            }
                            break
                        }
                    }
                }
            }
    }

    /**
     * Arms this tab on a ⌘/Ctrl primary click anywhere inside it, so every element's own click opens a new tab,
     * not only those with [target]. A [target] element arms again on the same release, which only adds its
     * bounds as the origin. A release that nothing consumed ran no click, so it drops the arm.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    fun Modifier.armOnModClick(): Modifier = pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                val button = event.button ?: continue
                val mods = event.keyboardModifiers
                val mode = windowClickMode(isMac, mods.isMetaPressed, mods.isCtrlPressed, mods.isShiftPressed, button)
                    ?: continue
                val down = event.changes.first()
                var moved = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (change.pressed) continue
                    val inside = change.position.x in 0f..size.width.toFloat() &&
                        change.position.y in 0f..size.height.toFloat()
                    val click = isTabClick(
                        consumed = change.isConsumed,
                        inside = inside,
                        movedPastSlop = moved,
                        heldMillis = change.uptimeMillis - down.uptimeMillis,
                        longPressMillis = viewConfiguration.longPressTimeoutMillis,
                    )
                    if (click) {
                        controller.armClick(tabId, mode, null)
                        // Clickables consume the release in the Main pass, before this Final pass.
                        val released = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                        if (released == null || !released.isConsumed) controller.disarm(tabId)
                    }
                    break
                }
            }
        }
    }

    /**
     * Drops this tab's pending arm on any press inside the tab. A modifier-click that never navigated
     * (an inner button, a checkbox) would otherwise send a later plain click to a new tab.
     */
    fun Modifier.disarmOnPress(): Modifier = pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press) controller.disarm(tabId)
            }
        }
    }

    /** The right-click menu, at the cursor. */
    @Composable
    fun Menu() {
        val request = menu ?: return
        fun pick(mode: TabOpenMode?) {
            menu = null
            if (mode != null) controller.arm(tabId, mode, request.origin)
            request.onOpen()
        }

        // Read once as the menu opens: other tabs already showing the title.
        val matches = remember(request) {
            request.item?.let { controller.tabsShowingTitle(it.url, it.source, except = tabId) }.orEmpty()
        }

        fun goTo(tab: TabId) {
            menu = null
            controller.goTo(tab)
        }

        val atCursor = rememberCursorPositionProvider()
        val density = LocalDensity.current
        val atElement = remember(request, density) { ElementMenuPosition(request.origin, density) }
        Popup(
            popupPositionProvider = if (request.fromKeyboard) atElement else atCursor,
            onDismissRequest = { menu = null },
            properties = PopupProperties(focusable = true),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
            ) {
                Column(Modifier.width(IntrinsicSize.Max).padding(vertical = 8.dp)) {
                    if (matches.isNotEmpty()) {
                        GoToOpenTab(matches, ::goTo)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    }
                    DropdownMenuItem(text = { Text(stringResource(Res.string.tabs_open)) }, onClick = { pick(null) })
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.tabs_open_in_new_tab)) },
                        onClick = { pick(TabOpenMode.Background) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.tabs_open_in_new_tab_and_switch)) },
                        onClick = { pick(TabOpenMode.Foreground) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.tabs_open_in_new_window)) },
                        onClick = { pick(TabOpenMode.NewWindow) },
                    )
                    request.onMore?.let { onMore ->
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.tabs_more)) },
                            onClick = {
                                menu = null
                                onMore()
                            },
                        )
                    }
                    if (request.extra.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp).testTag(TAB_MENU_EXTRAS_DIVIDER_TAG))
                        request.extra.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(entry.label) },
                                leadingIcon = entry.leadingIcon,
                                onClick = {
                                    menu = null
                                    entry.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * "Go to open tab": with one match, its window on the right and a click goes there; with more, a count and a
     * submenu to the right listing each match.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    private fun GoToOpenTab(matches: List<TabState>, onGoTo: (TabId) -> Unit) {
        val label = stringResource(Res.string.tabs_go_to_open_tab)
        val single = matches.singleOrNull()
        if (single != null) {
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = { WindowTag(single.id) },
                onClick = { onGoTo(single.id) },
            )
            return
        }

        var open by remember { mutableStateOf(false) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.onSizeChanged { size = it }) {
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(matches.size.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                },
                onClick = { open = true },
                modifier = Modifier.onPointerEvent(PointerEventType.Enter) { open = true },
            )
            val offset = with(LocalDensity.current) { DpOffset(size.width.toDp(), -size.height.toDp()) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = offset) {
                matches.forEach { match ->
                    DropdownMenuItem(
                        text = { Text(controller.keys.labelOf(match.current).text) },
                        leadingIcon = { WindowTag(match.id) },
                        onClick = { onGoTo(match.id) },
                    )
                }
            }
        }
    }

    /** "This window" for [tab] in this tab's window, else "Window N" by its 1-based place among the windows. */
    @Composable
    private fun WindowTag(tab: TabId) {
        fun windowHolding(id: TabId) = controller.windows.firstOrNull { w -> w.tabs.any { it.id == id } }
        // A tab closed while the menu is open is in no window.
        val window = windowHolding(tab) ?: return
        val text = if (window === windowHolding(tabId)) {
            stringResource(Res.string.tabs_this_window)
        } else {
            stringResource(Res.string.tabs_window_n, controller.windows.indexOf(window) + 1)
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Tags the divider before a menu's app entries. */
const val TAB_MENU_EXTRAS_DIVIDER_TAG = "tab_menu_extras_divider"

/**
 * Places a keyboard-opened menu just inside the element's lower left, in window coordinates, kept inside the window.
 * Without the element's bounds it uses the window's top left.
 */
private class ElementMenuPosition(private val element: Rect?, private val density: Density) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val inset = with(density) { 40.dp.roundToPx() }
        val lift = with(density) { 4.dp.roundToPx() }
        val x = (element?.left?.toInt() ?: 0) + inset
        val y = (element?.bottom?.toInt() ?: 0) - lift
        return IntOffset(
            x.coerceAtMost(windowSize.width - popupContentSize.width).coerceAtLeast(0),
            y.coerceAtMost(windowSize.height - popupContentSize.height).coerceAtLeast(0),
        )
    }
}

/**
 * Whether a modifier or middle press that just released counts as a click: not consumed, released
 * inside the element, no drag past touch slop, and shorter than a long press.
 */
fun isTabClick(consumed: Boolean, inside: Boolean, movedPastSlop: Boolean, heldMillis: Long, longPressMillis: Long): Boolean =
    !consumed && inside && !movedPastSlop && heldMillis < longPressMillis
