package com.programmersbox.animeworldtv.titles

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.player.LOADING_FADE_MILLIS
import com.programmersbox.animeworldtv.player.LoadingButton
import com.programmersbox.animeworldtv.player.LoadingLayout
import com.programmersbox.animeworldtv.player.LoadingPage
import com.programmersbox.animeworldtv.player.resumingAt
import com.programmersbox.animeworldtv.shell.goToDetails
import com.programmersbox.animeworldtv.shell.goToExtensions
import com.programmersbox.animeworldtv.ui.LocalTvFocusTracker
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** What can be done with a [TitleCard], for [TitleHost] and [TitlePanel]. */
class TitleActions(
    val open: (TitleCard) -> Unit,
    val resume: (TitleCard) -> Unit,
    val cancel: () -> Unit,
    val setFavorite: (TitleCard, favorite: Boolean) -> Unit,
    val getExtensions: () -> Unit,
)

@Composable
fun rememberTitleActions(opener: TitleOpener): TitleActions {
    val anime = koinInject<GenericAnimeTv>()
    val notifier = koinInject<InAppNotifier>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val startEpisode = koinInject<StartEpisode>()
    return remember(opener, anime, notifier, navActions, startEpisode) {
        TitleActions(
            open = { card ->
                val page = navActions.backStack.last()
                opener.open(card) {
                    // A phone can have opened the player meanwhile
                    if (navActions.backStack.last() != page) return@open
                    startEpisode.put(it.url, card.episodeUrl)
                    navActions.goToDetails(it, card.openedFrom)
                }
            },
            resume = { card ->
                val page = navActions.backStack.last()
                opener.resume(card) { episode, show ->
                    if (navActions.backStack.last() == page) anime.playUnderLoadingScreen(opener.scope, episode, show, navActions, notifier)
                }
            },
            cancel = opener::cancel,
            setFavorite = opener::setFavorite,
            getExtensions = navActions::goToExtensions,
        )
    }
}

/**
 * Plays [episode] in [scope], and returns once the loading screen covers the page. From then on Cancel is up to that
 * screen, and a source may take minutes to notice it.
 */
private suspend fun GenericAnimeTv.playUnderLoadingScreen(
    scope: CoroutineScope,
    episode: KmpChapterModel,
    show: KmpInfoModel,
    navActions: NavigationActions,
    notifier: InAppNotifier,
) {
    val playing = scope.launch(Dispatchers.IO) {
        try {
            chapterOnClick(episode, show.chapters, show, navActions)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // An outdated extension throws errors, not only exceptions
            notifier.error("Couldn't play ${episode.name}", e.message)
        }
    }
    try {
        merge(
            snapshotFlow { episodeLoader.state != null }.filter { it },
            flow {
                playing.join()
                emit(true)
            },
        ).first()
    } catch (e: CancellationException) {
        playing.cancel()
        throw e
    }
    // It fades in over this page
    if (playing.isActive) delay(LOADING_FADE_MILLIS.toLong())
}

/**
 * What is between OK on a card and the loading screen of its episode, or what went wrong there. It looks like that screen,
 * so nothing changes when that one takes over. Put it last in a box that fills the screen.
 */
@Composable
internal fun TitleHost(state: ResumeState?, actions: TitleActions) {
    val visible = state != null
    val tracker = LocalTvFocusTracker.current
    DisposableEffect(visible) {
        tracker.pageCoversMenu = visible
        onDispose { tracker.pageCoversMenu = false }
    }
    // Its details have the episodes that are left
    if (state is ResumeState.EpisodeGone) LaunchedEffect(state) { actions.open(state.card) }
    // Added for each state, so that it comes before the handlers of the page and the side menu
    if (visible) BackHandler(onBack = actions.cancel)

    LoadingPage(state) { shown ->
        val card = shown.card
        val resume = card.resume
        val busy = shown is ResumeState.Loading || shown is ResumeState.EpisodeGone
        val close = LoadingButton("Go back", onClick = actions.cancel)
        // One call for every state, so that the poster stays when the state changes
        LoadingLayout(
            posterUrl = card.imageUrl,
            posterHeaders = card.headers,
            title = when (shown) {
                is ResumeState.Loading, is ResumeState.EpisodeGone -> resume?.episodeName ?: card.title
                is ResumeState.Failed -> "Couldn't load ${card.title}"
                is ResumeState.NotInstalled -> "The extension for ${card.title} isn't installed"
            },
            subtitle = card.title.takeIf { busy && resume != null },
            detail = when {
                shown is ResumeState.Failed -> "The site may be down, or the TV may be offline."
                busy && resume != null -> resumingAt(resume.episodeUrl)
                else -> null
            },
            busy = busy,
            buttons = when (shown) {
                is ResumeState.Loading, is ResumeState.EpisodeGone ->
                    listOf(LoadingButton("Cancel", onClick = actions.cancel))

                is ResumeState.Failed -> listOf(
                    LoadingButton("Try again", primary = true) { actions.resume(card) },
                    LoadingButton("Details") { actions.open(card) },
                    close,
                )

                is ResumeState.NotInstalled -> listOf(
                    LoadingButton("Get extensions", primary = true) {
                        actions.cancel()
                        actions.getExtensions()
                    },
                    close,
                )
            },
        )
    }
}
