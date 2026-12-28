package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import org.koin.compose.viewmodel.koinViewModel

enum class LibraryTab(val label: String) {
    Favorites("Favorites"),
    Lists("Lists"),
    History("History"),
    Saved("Bookmarks and notes"),
}

internal val LibraryTab.focusKey get() = "tab:$name"

/** The focus keys of the row of tabs. Every tab puts them before its own. */
internal val LibraryTabKeys = LibraryTab.entries.map { it.focusKey }

/** Where a tab's own content starts, below the row of tabs. */
private val TabTop = TvSizes.SafeY + 50.dp

/**
 * Everything the user saved, one tab at a time.
 *
 * Each tab fills the whole page, so that its panels cover it, and puts the rest of its content in a layout with the
 * modifier it is given. It has the `RestoreFocus` of the page, which begins with its [focusKey].
 */
@Composable
fun LibraryScreen(titlesViewModel: TitlesViewModel = koinViewModel()) {
    val opener = titlesViewModel.opener
    val actions = rememberTitleActions(opener)
    val memory = rememberTvFocusMemory()
    var current by rememberSaveable { mutableStateOf(LibraryTab.Favorites) }
    // The way to the menu leads past the tabs before the current one
    memory.onReturn = { if (it in LibraryTabKeys) current.focusKey else it }

    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
            ) {
                LibraryTab.entries.forEach { tab ->
                    TvChip(
                        text = tab.label,
                        selected = tab == current,
                        onClick = { current = tab },
                        modifier = Modifier.focusMemory(memory, tab.focusKey),
                    )
                }
            }
            val content = Modifier
                .padding(start = TvSizes.ContentStart, top = TabTop)
                // To the current tab, not to the one that is right above
                .focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Up) memory.moveTo(current.focusKey) }
                }
                .focusGroup()
            when (current) {
                LibraryTab.Favorites -> FavoritesTab(memory, opener, actions, content)
                LibraryTab.Lists -> ListsTab(memory, content)
                LibraryTab.History -> HistoryTab(memory, opener, actions, content)
                LibraryTab.Saved -> SavedTab(memory, actions, content)
            }
        }
        TitleHost(opener.state, actions)
    }
}
