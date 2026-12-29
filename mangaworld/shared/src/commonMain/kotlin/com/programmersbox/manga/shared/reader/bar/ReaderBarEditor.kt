package com.programmersbox.manga.shared.reader.bar

import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.mangasettings.MaxBarItems
import com.programmersbox.mangasettings.isSeparator
import com.programmersbox.mangasettings.normalized

enum class BarZone { Bar, More }

/**
 * [full] is true when the edit was refused because the bar already holds [MaxBarItems].
 * [overflowedToMore] is true when a tap-add found the bar full and put the item in More instead.
 */
data class EditOutcome(val layout: ReaderBarLayout, val full: Boolean = false, val overflowedToMore: Boolean = false)

/** The message shown when an edit is refused because the bar already holds [MaxBarItems]. */
const val BarFullMessage = "Bar is full ($MaxBarItems max)"

/** Banner key for bar edit messages, so a repeat replaces the last one. */
const val BarFullMessageKey = "reader_bar_full"

/** Top-bar actions that move into the bottom bar (or More) when the layout holds them. */
private val TopBarItems = setOf(
    ReaderBarItem.Bookmark,
    ReaderBarItem.EditPage,
    ReaderBarItem.Translate,
    ReaderBarItem.Compare,
    ReaderBarItem.Bubbles,
    ReaderBarItem.Reload,
    ReaderBarItem.Dictionary,
    ReaderBarItem.Settings,
)

/** Pure editing rules for a [ReaderBarLayout]. Every result is [normalized]; items stay unique (separators aside). */
object ReaderBarEditor {
    private fun ReaderBarLayout.counted() = items.count { !it.isSeparator }

    private fun ReaderBarLayout.holds(item: ReaderBarItem) = item in items || item in more

    private fun List<ReaderBarItem>.insertedAt(index: Int, item: ReaderBarItem) =
        toMutableList().apply { add(index.coerceIn(0, size), item) }

    private fun ReaderBarLayout.zone(zone: BarZone) = if (zone == BarZone.Bar) items else more

    private fun ReaderBarLayout.withZone(zone: BarZone, list: List<ReaderBarItem>) =
        if (zone == BarZone.Bar) copy(items = list) else copy(more = list)

    fun insert(layout: ReaderBarLayout, item: ReaderBarItem, zone: BarZone, index: Int): EditOutcome {
        val where = when {
            item in layout.items -> BarZone.Bar to layout.items.indexOf(item)
            item in layout.more -> BarZone.More to layout.more.indexOf(item)
            else -> null
        }
        // Gap is unique, so a second one is a no-op; a non-separator may only be held once, so it moves.
        if (item == ReaderBarItem.Gap && where != null) return EditOutcome(layout)
        if (where != null && item != ReaderBarItem.Divider) return move(layout, where.first, where.second, zone, index)
        if (zone == BarZone.More && (item.isSeparator || layout.moreMenuOff)) return EditOutcome(layout)
        if (zone == BarZone.Bar && !item.isSeparator && layout.counted() >= MaxBarItems) return EditOutcome(layout, full = true)
        return EditOutcome(layout.withZone(zone, layout.zone(zone).insertedAt(index, item)).normalized())
    }

    fun move(layout: ReaderBarLayout, from: BarZone, fromIndex: Int, to: BarZone, toIndex: Int): EditOutcome {
        val source = layout.zone(from)
        if (fromIndex !in source.indices) return EditOutcome(layout)
        val item = source[fromIndex]
        if (from == to) {
            val list = source.toMutableList().apply { removeAt(fromIndex) }.insertedAt(toIndex, item)
            return EditOutcome(layout.withZone(to, list).normalized())
        }
        if (to == BarZone.More && (item.isSeparator || layout.moreMenuOff)) return EditOutcome(layout)
        if (to == BarZone.Bar && !item.isSeparator && layout.counted() >= MaxBarItems) return EditOutcome(layout, full = true)
        val removed = layout.withZone(from, source.toMutableList().apply { removeAt(fromIndex) })
        return EditOutcome(removed.withZone(to, removed.zone(to).insertedAt(toIndex, item)).normalized())
    }

    fun remove(layout: ReaderBarLayout, zone: BarZone, index: Int): ReaderBarLayout {
        val list = layout.zone(zone)
        if (index !in list.indices) return layout
        return layout.withZone(zone, list.toMutableList().apply { removeAt(index) }).normalized()
    }

    fun tapAdd(layout: ReaderBarLayout, item: ReaderBarItem): EditOutcome = when {
        item != ReaderBarItem.Divider && layout.holds(item) -> EditOutcome(layout)
        item.isSeparator || layout.counted() < MaxBarItems ->
            EditOutcome(layout.copy(items = layout.items + item).normalized())
        layout.moreMenuOff -> EditOutcome(layout, full = true)
        else -> EditOutcome(layout.copy(more = layout.more + item).normalized(), overflowedToMore = true)
    }

    fun setMoreMenu(layout: ReaderBarLayout, on: Boolean): ReaderBarLayout =
        layout.copy(moreMenuOff = !on).normalized()

    /** [EditOutcome.full] when Pages can't go on: the bar is full and More is off. */
    fun setPages(layout: ReaderBarLayout, shown: Boolean): EditOutcome = when {
        shown -> if (layout.holds(ReaderBarItem.Pages)) EditOutcome(layout) else tapAdd(layout, ReaderBarItem.Pages)
        else -> EditOutcome(
            layout.copy(
                items = layout.items.filterNot { it == ReaderBarItem.Pages },
                more = layout.more.filterNot { it == ReaderBarItem.Pages },
            ).normalized()
        )
    }

    /** [translateToolsSupported]: Compare and Bubbles only render where translate sits in the top bar (desktop). */
    private fun supported(
        item: ReaderBarItem,
        editPageSupported: Boolean,
        translateToolsSupported: Boolean,
        translateSupported: Boolean,
    ) = when (item) {
        ReaderBarItem.Translate -> translateSupported
        ReaderBarItem.EditPage -> editPageSupported
        ReaderBarItem.Compare, ReaderBarItem.Bubbles -> translateToolsSupported
        else -> true
    }

    fun available(
        layout: ReaderBarLayout,
        editPageSupported: Boolean,
        translateToolsSupported: Boolean,
        translateSupported: Boolean = platformFeatures.translation,
    ): List<ReaderBarItem> =
        ReaderBarItem.entries.filter { item ->
            supported(item, editPageSupported, translateToolsSupported, translateSupported) &&
                (item == ReaderBarItem.Divider || !layout.holds(item))
        }

    /** [layout] without the items this platform's reader can't show (for presets). */
    fun supportedOnly(
        layout: ReaderBarLayout,
        editPageSupported: Boolean,
        translateToolsSupported: Boolean,
        translateSupported: Boolean = platformFeatures.translation,
    ): ReaderBarLayout =
        layout.copy(
            items = layout.items.filter { supported(it, editPageSupported, translateToolsSupported, translateSupported) },
            more = layout.more.filter { supported(it, editPageSupported, translateToolsSupported, translateSupported) },
        ).normalized()

    fun hiddenFromTopBar(layout: ReaderBarLayout): Set<ReaderBarItem> {
        val shown = if (layout.moreMenuOff) layout.items else layout.items + layout.more
        return shown.filterTo(mutableSetOf()) { it in TopBarItems }
    }
}

/** Where the translate options popover anchors: 文A on the floating bar, ⋯ (Translate in More), 文A in the top bar, or nowhere. */
enum class TranslateOptionsAnchor { Bar, More, TopBar, None }

/** [translateOnTopBar] is true where the platform puts 文A in the top bar (desktop) unless the layout holds it. */
fun translateOptionsAnchor(layout: ReaderBarLayout, translateOnTopBar: Boolean): TranslateOptionsAnchor = when {
    ReaderBarItem.Translate in layout.items -> TranslateOptionsAnchor.Bar
    !layout.moreMenuOff && ReaderBarItem.Translate in layout.more -> TranslateOptionsAnchor.More
    translateOnTopBar -> TranslateOptionsAnchor.TopBar
    else -> TranslateOptionsAnchor.None
}
