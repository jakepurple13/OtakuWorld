package com.programmersbox.animeworldtv.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.browse.BrowseScreen
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

/** The TV's own screens, in place of the phone's `buildKmpGraph()`. */
@OptIn(KoinExperimentalAPI::class)
fun tvNavGraph(): Module = module {
    navigation<Screen.RecentScreen> { BrowseScreen() }
    navigation<Screen.ExtensionListScreen> { Placeholder("Extensions is not built yet") }
}

/** Shown instead of crashing for a page without an entry in [tvNavGraph]. */
internal fun missingPageEntry(key: NavKey): NavEntry<NavKey> = NavEntry(key) {
    val navActions = LocalNavActions.current
    val memory = rememberTvFocusMemory()
    TvMessage(
        title = "This page isn't on TV yet",
        text = null,
        modifier = Modifier.padding(start = TvSizes.ContentStart),
    ) {
        TvButton("Go back", onClick = { navActions.popBackStack() }, modifier = Modifier.focusMemory(memory, "back"))
    }
    RestoreFocus(memory, listOf("back"), "back")
}

// Until the real screens are here
@Composable
private fun Placeholder(text: String) {
    val memory = rememberTvFocusMemory()
    Box(Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY)) {
        TvButton(text, onClick = {}, modifier = Modifier.focusMemory(memory, text))
    }
    RestoreFocus(memory, listOf(text), text)
}
