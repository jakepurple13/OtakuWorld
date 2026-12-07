package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Rect
import dev.nucleusframework.window.tao.TabWindowGroup
import dev.nucleusframework.window.tao.TabWorkspace

/** The id [TabWorkspace] knows this tab by. */
fun TabId.key(): String = "t$v"

/** The id of the [TabWindowGroup] a window starts with, before a tear-off maps it to another one. */
fun WindowId.key(): String = "w$v"

private fun tabIdOf(key: String): TabId? = key.takeIf { it.startsWith("t") }?.drop(1)?.toLongOrNull()?.let(::TabId)

/** Puts a pinned Home tab at index 0 of [window], adding one when it has none. */
fun TabsController.ensureHome(window: WindowId) = addHomeIfMissing(window)

/**
 * Keeps a [TabsController] and a Nucleus [TabWorkspace] in step. The controller is the source of truth for which tabs
 * exist and their history; the workspace is the source of truth for placement and order after a drag.
 *
 * The app declares every controller tab with `Tab(workspace, id = tab.key(), group = groupIdFor(window))`, in one flat
 * loop keyed on `tab` and [declaration], calls [pushToWorkspace] after controller changes and [onWorkspaceChanged]
 * after workspace changes. Browser-style: every window has its own pinned Home at index 0, which cannot be closed.
 */
class TabWorkspaceBridge(val controller: TabsController, val workspace: TabWorkspace) {

    /** Windows whose group is not [WindowId.key]: those a tear-off created. */
    private val groupIds = mutableMapOf<WindowId, String>()

    /** Tabs the workspace has declared. One of them missing from it now was closed there. */
    private val seen = mutableSetOf<TabId>()

    /** Bumped to declare a tab again, after the workspace closed a Home that must stay. */
    private val declarations = mutableStateMapOf<TabId, Int>()

    /** Set while one side is being written, so a listener on it doesn't write the other side back mid-way. */
    private var syncing = false

    /**
     * Asked to close a window: its title-bar close, or × on the Home of a window that has only its Home. The app sets
     * it to its window-close handler (which, for the last window, quits instead of closing).
     */
    var onWindowCloseRequest: (WindowId) -> Unit = { controller.closeWindow(it) }

    /**
     * Set by every controller change made outside a sync. The ordering rule: controller changes not pushed yet are
     * pushed before a workspace change is mirrored, so the workspace's older placement never reverts them.
     */
    private var dirty = false

    init {
        controller.addListener { if (!syncing) dirty = true }
        // Home first in every group; nothing goes before it.
        workspace.constrainIndex = { id, group, index ->
            if (isPinned(id)) 0 else index.coerceAtLeast(group.ids.count { it != id && isPinned(it) })
        }
    }

    private fun isPinned(key: String) = tabIdOf(key)?.let(controller::findTab)?.pinned == true

    /** The group [window] is declared into. */
    fun groupIdFor(window: WindowId): String = groupIds[window] ?: window.key()

    /** The controller window [group] shows, or null for a group no window has yet. */
    fun windowFor(group: TabWindowGroup): BrowserWindowState? =
        controller.windows.firstOrNull { groupIdFor(it.id) == group.id }

    /** Part of the key the app declares [tab] under; it changes when [tab] must be declared again. */
    fun declaration(tab: TabId): Int = declarations[tab] ?: 0

    /** Controller to workspace: every window has its Home, closed tabs go, and each group's order and selection follow. */
    fun pushToWorkspace() {
        if (syncing) return
        syncing = true
        dirty = false
        try {
            controller.windows.toList().forEach { controller.ensureHome(it.id) }
            val live = controller.windows.flatMap { window -> window.tabs.map { it.id } }.toSet()
            groupIds.keys.retainAll(controller.windows.map { it.id }.toSet())
            declarations.keys.retainAll(live)
            workspace.tabs.map { it.id }
                .filter { key -> tabIdOf(key)?.let { it !in live } == true }
                .forEach { key ->
                    workspace.close(key)
                    tabIdOf(key)?.let(seen::remove)
                }
            controller.windows.forEach(::pushWindow)
        } finally {
            syncing = false
        }
    }

    private fun pushWindow(window: BrowserWindowState) {
        val declared = window.tabs.filter { workspace.tab(it.id.key()) != null }
        if (declared.isEmpty()) return
        val group = workspace.group(groupIdFor(window.id))
            ?: newGroup(window, declared.first().id)
            ?: return
        declared.forEachIndexed { index, tab ->
            val key = tab.id.key()
            if (workspace.tab(key)?.group === group) workspace.reorder(key, index) else workspace.move(key, group, index)
        }
        window.activeId.value.takeIf { active -> declared.any { it.id == active } }?.let { workspace.select(it.key()) }
    }

    /** A window the controller made from tabs the workspace already has (a controller tear-out): a group for it. */
    private fun newGroup(window: BrowserWindowState, first: TabId): TabWindowGroup? {
        val bounds = window.bounds.value ?: TabsController.DefaultWindowBounds
        val rect = Rect(bounds.x.value, bounds.y.value, (bounds.x + bounds.width).value, (bounds.y + bounds.height).value)
        val group = workspace.tearOff(first.key(), rect, 1f) ?: return null
        // The tab was alone in another window's group, which moved instead: leave that window its group.
        if (windowFor(group)?.let { it !== window } == true) return null
        groupIds[window.id] = group.id
        return group
    }

    /**
     * Workspace to controller: closes, tear-offs, moves between windows, order and selection. A Home closed in the
     * workspace is declared again; a Home dragged into another window goes back, unless its own window is gone.
     */
    fun onWorkspaceChanged() {
        if (syncing) return
        if (dirty) pushToWorkspace()
        syncing = true
        try {
            // The controller's choice of selection wins in windows that changed; the workspace's in the others.
            val touched = mutableSetOf<WindowId>()
            workspace.tabs.mapNotNull { tabIdOf(it.id) }
                .filter { it !in seen && controller.findTab(it) != null }
                .forEach { tab ->
                    // A first declaration selects the tab in the workspace; that is not the user's choice.
                    seen += tab
                    touched += controller.windowOf(tab).id
                }
            mirrorCloses(touched)
            mirrorTearOffs(touched)
            mirrorMoves(touched)
            workspace.groups.forEach { group ->
                val window = windowFor(group) ?: return@forEach
                controller.arrange(window.id, group.ids.mapNotNull(::tabIdOf))
            }
            workspace.groups.forEach { group ->
                val window = windowFor(group)?.takeIf { it.id !in touched } ?: return@forEach
                val selected = group.selectedId?.let(::tabIdOf) ?: return@forEach
                if (selected != window.activeId.value && window.tabs.any { it.id == selected }) controller.activate(selected)
            }
        } finally {
            syncing = false
        }
        pushToWorkspace()
    }

    private fun mirrorCloses(touched: MutableSet<WindowId>) {
        controller.windows.toList().forEach { window ->
            val gone = window.tabs.filter { it.id in seen && workspace.tab(it.id.key()) == null }
            if (gone.isEmpty()) return@forEach
            touched += window.id
            gone.forEach { seen -= it.id }
            gone.filter { !it.pinned }.forEach { controller.close(it.id) }
            // The stock strip has × on Home too. With other tabs left it is refused; in a Home-only window it is
            // the window's close, through the same handler as its title-bar close.
            gone.filter { it.pinned }.forEach { home ->
                val still = controller.windows.firstOrNull { it.id == window.id } ?: return@forEach
                if (still.tabs.all { it.pinned }) onWindowCloseRequest(window.id)
                // Refused, or the request left the window open (the last one, while the app decides to quit).
                if (controller.findTab(home.id) != null) declarations[home.id] = declaration(home.id) + 1
            }
        }
    }

    private fun mirrorTearOffs(touched: MutableSet<WindowId>) {
        workspace.groups.toList().forEach { group ->
            if (windowFor(group) != null) return@forEach
            val tabs = group.ids.mapNotNull(::tabIdOf).filter { controller.findTab(it) != null }
            val first = tabs.firstOrNull() ?: return@forEach
            val source = controller.windowOf(first).id
            val position = group.position
            val bounds = TabsController.DefaultWindowBounds.copy(
                x = position?.x ?: TabsController.DefaultWindowBounds.x,
                y = position?.y ?: TabsController.DefaultWindowBounds.y,
                width = group.size.width,
                height = group.size.height,
            )
            val window = if (controller.findTab(first)!!.pinned) {
                controller.tearOutHome(first, bounds)
            } else {
                controller.tearOut(first, bounds)
            }
            groupIds[window] = group.id
            touched += source
            touched += window
            tabs.drop(1).forEachIndexed { index, tab -> controller.move(tab, window, index + 1) }
            controller.ensureHome(window)
        }
    }

    private fun mirrorMoves(touched: MutableSet<WindowId>) {
        // Every other tab first: a window merged into another (its only tab dragged onto a strip) loses its group,
        // and its Home goes with it only once nothing else is left to move out.
        listOf(false, true).forEach { homes ->
            workspace.groups.toList().forEach { group ->
                val window = windowFor(group) ?: return@forEach
                group.ids.forEachIndexed { index, key ->
                    val tab = tabIdOf(key)?.let(controller::findTab)?.takeIf { it.pinned == homes } ?: return@forEachIndexed
                    val from = controller.windowOf(tab.id)
                    if (from === window) return@forEachIndexed
                    touched += from.id
                    touched += window.id
                    when {
                        !tab.pinned -> controller.move(tab.id, window.id, index)
                        // Its window is gone: it has no Home to go back to.
                        workspace.group(groupIdFor(from.id)) == null -> controller.closeWindow(from.id)
                        // Otherwise refused: pushToWorkspace puts it back.
                        else -> Unit
                    }
                }
            }
        }
    }
}
