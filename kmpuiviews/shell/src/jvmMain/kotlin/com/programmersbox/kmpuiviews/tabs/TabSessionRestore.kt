package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import dev.nucleusframework.window.tao.TabGroupSnapshot
import dev.nucleusframework.window.tao.TabLayoutSnapshot
import dev.nucleusframework.window.tao.TaoMonitors
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonElement

/** How long tab, stack and window changes settle before the session is written. */
const val TAB_SESSION_SAVE_DEBOUNCE_MS = 1_000L

/**
 * Every window and tab, each with its whole history and where it is in it. Keys [encode] can't save are skipped, and a
 * tab with none left is left out. [layout] is the workspace's: each window's bounds come from its group ([groupOf]),
 * where the user last put it, else from what the window was opened with.
 */
fun TabsController.toSession(
    encode: (NavKey) -> JsonElement?,
    layout: TabLayoutSnapshot? = null,
    groupOf: (WindowId) -> String = { it.key() },
): TabSession {
    val saved = layout?.toSaved()
    return TabSession(
        windows = windows.map { window ->
            val tabs = window.tabs.mapNotNull { tab ->
                val (entries, index) = keepConvertible(tab.nav.history.entries, tab.nav.history.index, encode)
                entries.takeIf { it.isNotEmpty() }
                    ?.let { tab.id to TabSessionEntry(tab.pinned, it, index) }
            }
            val group = groupOf(window.id)
            WindowSession(
                bounds = saved?.groups?.firstOrNull { it.id == group }?.bounds ?: window.bounds.value,
                activeIndex = tabs.indexOfFirst { it.first == window.activeId.value }.coerceAtLeast(0),
                tabs = tabs.map { it.second },
                group = group,
            )
        },
        layout = saved,
    )
}

/**
 * What to hand `TabWorkspace.restore` after a session restore: every window's group, its tabs and selection, and
 * where its window goes. A window with no saved bounds is left out, so the platform places it.
 */
fun restoredLayout(controller: TabsController, groupOf: (WindowId) -> String): TabLayoutSnapshot = TabLayoutSnapshot(
    groups = controller.windows.mapNotNull { window ->
        val bounds = window.bounds.value ?: return@mapNotNull null
        TabGroupSnapshot(
            id = groupOf(window.id),
            tabIds = window.tabs.map { it.id.key() },
            selectedId = window.activeId.value.key(),
            position = DpOffset(bounds.x, bounds.y),
            size = DpSize(bounds.width, bounds.height),
        )
    }
)

/** These bounds, or the default spot when they are off-screen (a screen since unplugged). */
private fun WindowBounds.onScreenOrDefault(onScreen: (WindowBounds) -> Boolean): WindowBounds =
    takeIf(onScreen) ?: TabsController.DefaultWindowBounds

/** The bounds [saved] was last seen at: its group's in [layout] when there is one, else its own. */
private fun WindowSession.lastBounds(layout: SavedTabLayout?): WindowBounds? =
    layout?.groups?.firstOrNull { it.id == group }?.bounds ?: bounds

/**
 * Applies the "When the app opens" choice. Until onboarding is done only Home is shown, so nothing hides it. The first
 * window's position and size come back whatever the choice.
 */
fun TabsController.startSession(
    onLaunch: OnLaunch,
    onboardingDone: Boolean,
    session: TabSession?,
    decode: (JsonElement) -> NavKey?,
    onScreen: (WindowBounds) -> Boolean = ::isOnScreen,
) {
    val first = windows.first()
    session?.windows?.firstOrNull()?.lastBounds(session.layout)?.let { first.bounds.value = it.onScreenOrDefault(onScreen) }
    if (!onboardingDone) return
    when (onLaunch) {
        OnLaunch.Restore -> session?.let { restore(it, decode, onScreen) }
        OnLaunch.Home -> Unit
        OnLaunch.NewTab -> {
            val page = restoredTab(listOf(NewTabRoute), -1)
            first.tabs.add(page)
            activate(page.id)
        }
    }
}

/**
 * Restores [session]'s windows, every one alike: each gets its tabs, its own Home (with the Home history it saved) and
 * its bounds. The first restored window goes into the window the controller starts with; each other one is a new
 * window. Each history keeps its decodable entries; a tab with none is dropped, and a window left with nothing (not
 * even its Home) is not recreated. Restored tabs stay parked until first shown.
 */
fun TabsController.restore(
    session: TabSession,
    decode: (JsonElement) -> NavKey?,
    onScreen: (WindowBounds) -> Boolean = ::isOnScreen,
) {
    class Restored(val saved: WindowSession, val home: Pair<List<NavKey>, Int>?, val tabs: List<TabState?>)

    val restored = session.windows.map { saved ->
        var home: Pair<List<NavKey>, Int>? = null
        val tabs = saved.tabs.map { entry ->
            val (entries, index) = keepConvertible(entry.backStack, entry.index, decode)
            when {
                // A tab whose root page is gone is dropped whole, not left starting at one of its sub-pages.
                entries.isEmpty() || entry.backStack.firstOrNull()?.let(decode) == null -> null
                // One Home per window, whatever the file holds: the first saved Home's history goes into it.
                entry.pinned -> {
                    if (home == null) home = entries to index
                    null
                }
                else -> restoredTab(entries, index)
            }
        }
        Restored(saved, home, tabs)
    }
    val kept = restored.filter { window -> window.home != null || window.tabs.any { it != null } }

    val first = windows.first()
    val actives = kept.mapIndexed { i, window ->
        val tabs = window.tabs.filterNotNull()
        val bounds = window.saved.lastBounds(session.layout)
        val target = if (i == 0) {
            bounds?.let { first.bounds.value = it.onScreenOrDefault(onScreen) }
            tabs.forEach { first.tabs.add(it) }
            first
        } else {
            val window = restoredWindow(tabs.firstOrNull(), bounds?.onScreenOrDefault(onScreen) ?: TabsController.DefaultWindowBounds)
            tabs.drop(1).forEach { window.tabs.add(it) }
            window
        }
        val home = target.tabs.first { it.pinned }
        window.home?.let { (entries, index) ->
            home.nav.restoreHistory(entries, index)
            markRestored(home)
        }
        // The tab it showed; Home when that was Home or no longer decodes.
        window.saved.activeIndex.let(window.tabs::getOrNull) ?: home
    }
    // The first window last, so it ends up focused.
    actives.asReversed().forEach { activate(it.id) }
}

/**
 * Queues the session on [writes] [TAB_SESSION_SAVE_DEBOUNCE_MS] after tabs, stacks or windows stop changing. Runs until
 * cancelled. The quit save goes on the same queue, so it always lands after any autosave, and quit waits for both.
 * Window bounds are not Compose state, so [layoutChanges] tells it a window moved or was resized: that saves too, after
 * the same debounce. Only the changes are watched; the session, with [layout], is built once they settle, so a drag's
 * stream of moves costs a counter bump each, not an encode and a workspace snapshot.
 */
@OptIn(FlowPreview::class)
suspend fun TabSessionStore.autosave(
    controller: TabsController,
    writes: PendingWrites = PendingWrites.App,
    layout: () -> TabLayoutSnapshot? = { null },
    groupOf: (WindowId) -> String = { it.key() },
    layoutChanges: WindowLayoutChanges? = null,
) {
    val tabs = snapshotFlow { controller.toSession(::encode, null, groupOf) }
    val moves = layoutChanges?.let { changes -> snapshotFlow { changes.revision } } ?: flowOf(0)
    combine(tabs, moves) { _, _ -> }
        .debounce(TAB_SESSION_SAVE_DEBOUNCE_MS)
        .collect {
            val session = controller.toSession(::encode, layout(), groupOf)
            writes.launch { write(session) }
        }
}

/** Bumped on every window move or resize, which [autosave] watches: a window's bounds are not Compose state. */
class WindowLayoutChanges {
    var revision: Int by mutableIntStateOf(0)
        private set

    fun changed() {
        revision++
    }
}

/**
 * The items [convert] can handle, and where [index] lands among them: the last kept item at or before it (0 if none).
 * A negative [index] means the last item. Where items were left out between two equal ones, only one of those is kept.
 */
private fun <A, B : Any> keepConvertible(items: List<A>, index: Int, convert: (A) -> B?): Pair<List<B>, Int> {
    val at = if (index < 0) items.lastIndex else index
    val kept = mutableListOf<B>()
    var keptIndex = 0
    var skipped = false
    items.forEachIndexed { i, item ->
        val converted = convert(item)
        if (converted == null) {
            skipped = true
            return@forEachIndexed
        }
        if (!skipped || converted != kept.lastOrNull()) kept += converted
        skipped = false
        if (i <= at) keptIndex = kept.lastIndex
    }
    return kept to keptIndex
}

/**
 * Whether some of [bounds]' title bar is on a connected screen. Asks Tao, not AWT: the Tao backend never starts the AWT
 * toolkit. A window's dp position is its physical pixels over its own monitor's scale, so each monitor is read at its own.
 */
internal fun isOnScreen(bounds: WindowBounds): Boolean = titleBarOnScreen(bounds, TaoMonitors.all().map { it.boundsDp() })

/** Whether the top [TITLE_BAR_CHECK_HEIGHT] of [bounds] overlaps any of [screens]. */
internal fun titleBarOnScreen(bounds: WindowBounds, screens: List<DpRect>): Boolean {
    val right = bounds.x + bounds.width
    val bottom = bounds.y + TITLE_BAR_CHECK_HEIGHT
    return screens.any { it.left < right && bounds.x < it.right && it.top < bottom && bounds.y < it.bottom }
}

private val TITLE_BAR_CHECK_HEIGHT = 40.dp
