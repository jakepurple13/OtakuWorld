package com.programmersbox.animeworldtv.shell

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCoverCard
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.MainScope
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * The shell around small pages, each a row of covers tagged `"<page> <n>"`. OK on a Home cover opens the details
 * page, which fills the screen. Holding OK on any cover opens a panel.
 */
class TvShellFixture(private val compose: AndroidComposeTestRule<*, out ComponentActivity>) {
    val actions = Navigation3Actions(TvHome)
    val notifier: InAppNotifier = DefaultInAppNotifier(MainScope())

    /** How many covers a page has. None stands for a page that is loading. */
    val covers = mutableStateMapOf("home" to 12, "browse" to 3, "settings" to 3, "extensions" to 3, "history" to 3, "details" to 3)
    /** Asks for focus the way a careless page could. */
    val pageFocus = FocusRequester()
    var panelOpen by mutableStateOf(false)

    lateinit var inputMode: InputModeManager
        private set

    private val koin = koinApplication { modules(module { single { notifier } }) }

    private val pages = entryProvider<NavKey> {
        entry<TvHome> { Page("home") { actions.navigate(Details) } }
        entry<Screen.RecentScreen> { Page("browse") {} }
        entry<Screen.Settings> { Page("settings") { actions.navigate(Screen.HistoryScreen) } }
        entry<Screen.ExtensionListScreen> { Page("extensions") {} }
        entry<Screen.HistoryScreen> {
            Page("history") {}
            // Left of the covers, but higher up
            Box(Modifier.padding(start = TvSizes.ContentStart, top = 40.dp)) {
                TvButton("Aside", onClick = {}, modifier = Modifier.testTag("aside"))
            }
        }
        entry<Screen.AboutScreen>(metadata = FullScreenMetadata) { Page("details") {} }
    }

    fun show() = compose.setContent {
        KoinIsolatedContext(koin) {
            inputMode = LocalInputModeManager.current
            TvTheme { TvShell(actions, EpisodeLoader(), pages) }
        }
    }

    @Composable
    private fun Page(name: String, onClick: () -> Unit) {
        val start = if (name == "history") 400.dp else TvSizes.ContentStart
        val memory = rememberTvFocusMemory()
        val keys = List(covers.getValue(name)) { "$name $it" }
        Row(
            Modifier
                .fillMaxSize()
                .padding(start = start, top = 200.dp)
                .testTag(name)
                .focusRequester(pageFocus)
                .focusGroup()
        ) {
            LazyRow {
                items(keys, key = { it }) {
                    TvCoverCard(
                        title = it,
                        imageUrl = "",
                        headers = emptyMap(),
                        onClick = onClick,
                        onHold = { panelOpen = true },
                        modifier = Modifier.animateItem().testTag(it).focusMemory(memory, it),
                    )
                }
            }
        }
        RestoreFocus(memory, keys, keys.firstOrNull())
        val row = TvPanelItem(key = "row", title = "Panel row") {}
        TvPanel(panelOpen, "Panel", null, listOf(row), onDismiss = { panelOpen = false })
    }

    fun assertFocused(cover: String) = compose.onNodeWithTag(cover).assertIsFocused()

    fun menuItem(destination: TvDestination): SemanticsNodeInteraction =
        compose.onNode(hasText(destination.label) and hasClickAction())

    val menuIsOpen get() = menuItem(TvDestination.Home).getBoundsInRoot().width > TvSizes.RailClosed

    companion object {
        val Details = Screen.AboutScreen
    }
}
