package com.programmersbox.animeworldtv.home

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.programmersbox.animeworldtv.player.LoadingButton
import com.programmersbox.animeworldtv.player.LoadingLayout
import com.programmersbox.animeworldtv.player.LoadingPage
import com.programmersbox.animeworldtv.player.resumingAt
import com.programmersbox.animeworldtv.ui.LocalTvFocusTracker

/**
 * What is between OK on a card and the loading screen of its episode, or what went wrong there. It looks like that screen,
 * so nothing changes when that one takes over. Put it last in a box that fills the screen.
 */
@Composable
internal fun ResumeHost(state: ResumeState?, actions: HomeActions) {
    val visible = state != null
    val tracker = LocalTvFocusTracker.current
    DisposableEffect(visible) {
        tracker.pageCoversMenu = visible
        onDispose { tracker.pageCoversMenu = false }
    }
    // Its details have the episodes that are left
    if (state is ResumeState.EpisodeGone) LaunchedEffect(state) { actions.open(state.card) }
    // Added for each state, so that it comes before the handlers of the page and the side menu
    if (visible) BackHandler(onBack = actions.cancelResume)

    LoadingPage(state) { shown ->
        val card = shown.card
        val close = LoadingButton("Go back", onClick = actions.cancelResume)
        when (shown) {
            is ResumeState.Loading, is ResumeState.EpisodeGone -> LoadingLayout(
                posterUrl = card.imageUrl,
                posterHeaders = card.headers,
                title = card.resume?.episodeName ?: card.title,
                subtitle = card.title.takeIf { card.resume != null },
                detail = card.resume?.let { resumingAt(it.episodeUrl) },
                busy = true,
                buttons = listOf(LoadingButton("Cancel", onClick = actions.cancelResume)),
            )

            is ResumeState.Failed -> LoadingLayout(
                posterUrl = card.imageUrl,
                posterHeaders = card.headers,
                title = "Couldn't load ${card.title}",
                subtitle = null,
                detail = "The site may be down, or the TV may be offline.",
                busy = false,
                buttons = listOf(
                    LoadingButton("Try again", primary = true) { actions.resume(card) },
                    LoadingButton("Details") { actions.open(card) },
                    close,
                ),
            )

            is ResumeState.NotInstalled -> LoadingLayout(
                posterUrl = card.imageUrl,
                posterHeaders = card.headers,
                title = "The extension for ${card.title} isn't installed",
                subtitle = null,
                detail = null,
                busy = false,
                buttons = listOf(
                    LoadingButton("Get extensions", primary = true) {
                        actions.cancelResume()
                        actions.getExtensions()
                    },
                    close,
                ),
            )
        }
    }
}
