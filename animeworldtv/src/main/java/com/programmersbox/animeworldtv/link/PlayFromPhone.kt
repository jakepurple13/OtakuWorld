package com.programmersbox.animeworldtv.link

import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.PlaybackStart
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.titles.awaitSource
import com.programmersbox.animeworldtv.titles.loadShow
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

private const val MAX_TITLE = 200

/** Longer than any real link or source name. One that was cut off would be another one. */
private const val MAX_KEY = 8_192

/** Opens the player for an episode that a phone sent. */
class PlayFromPhone(
    private val sources: SourceRepository,
    private val anime: GenericAnimeTv,
    private val remote: PlayerRemote,
    private val patience: Duration = 5.seconds,
) {
    // Its own, because a source may not notice that nobody waits for it anymore
    private val lookups = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Returns once the player opens, or [onError] was called. What plays goes on until then.
     *
     * @param onError gets the reason, also when playing fails later
     */
    suspend fun play(request: LinkPlayRequest, navController: NavigationActions, onError: (String?) -> Unit = {}) {
        val asked = request.checked() ?: return onError("The TV can't open this link")
        // For Up next and the history. The episode plays without it too.
        val nowPlaying = withTimeoutOrNull(patience) {
            try {
                find(asked)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // An outdated extension throws errors, even when asked for its name
                null
            }
        }
        val storage = KmpStorage(link = asked.url, mimeType = asked.mimeType, subtitles = asked.subtitles)
        storage.headers.putAll(asked.headers)
        val screen = VideoScreen(
            showPath = asked.url,
            showName = asked.episodeName,
            downloadOrStream = false,
            // It is in the headers
            referer = "",
            episodeUrl = asked.episodeUrl,
            itemUrl = asked.itemUrl,
            episodeName = asked.episodeName,
            source = asked.source,
        )
        val start = PlaybackStart(
            positionMs = asked.startPositionMs,
            subtitle = asked.selectedSubtitle ?: PlaybackStart.NO_SUBTITLE,
            subtitleOrigin = asked.subtitleOrigin,
            incognito = asked.incognito,
            onError = onError,
            requestId = asked.id,
        )
        withContext(Dispatchers.Main) {
            remote.prepareToSwitch()
            anime.playFromPhone(storage, screen, asked.showTitle, asked.posterUrl, nowPlaying, start, navController)
        }
    }

    private suspend fun find(request: LinkPlayRequest): NowPlaying? {
        val itemUrl = request.itemUrl ?: return null
        val episodeUrl = request.episodeUrl ?: return null
        val source = sources.awaitSource(request.source ?: return null) ?: return null
        val item = KmpItemModel(request.showTitle, "", itemUrl, request.posterUrl.orEmpty(), source)
        val show = item.loadShow(lookups, patience) ?: return null
        return show.chapters.find { it.url == episodeUrl }?.let { NowPlaying(show, it) }
    }
}

/** What of this the TV may use. Null if it can't be played: a phone must not open the TV's own files and apps. */
private fun LinkPlayRequest.checked(): LinkPlayRequest? {
    if (!url.isWebLink()) return null
    val usable = subtitles.withIndex().filter { (_, subtitle) -> subtitle.url.isWebLink() }
    return copy(
        showTitle = showTitle.asTitle(),
        episodeName = episodeName.asTitle(),
        posterUrl = posterUrl?.takeIf { it.isWebLink() },
        headers = headers.wellFormed(),
        subtitles = usable.map { (_, subtitle) ->
            subtitle.copy(lang = subtitle.lang.asTitle(), headers = subtitle.headers.wellFormed())
        },
        selectedSubtitle = usable.indexOfFirst { it.index == selectedSubtitle }.takeIf { it >= 0 },
        // The player checks it against the length, once it knows that
        startPositionMs = startPositionMs.coerceIn(0, 1.days.inWholeMilliseconds),
        subtitleOrigin = if (subtitleOrigin == "downloaded") subtitleOrigin else "source",
        itemUrl = itemUrl?.asKey(),
        episodeUrl = episodeUrl?.asKey(),
        source = source?.asKey(),
        id = id?.asId(),
    )
}

private fun String.isWebLink(): Boolean {
    if (length > MAX_KEY || any(Char::isISOControl)) return false
    val uri = toUri()
    return uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrEmpty()
}

private fun String.asTitle() = filterNot(Char::isISOControl).trim().take(MAX_TITLE)
/** It is part of every state. */
private fun String.asId() = takeIf { it.length <= 64 }
private fun String.asKey() = takeIf { it.isNotBlank() && it.length <= MAX_KEY }

/** Android's HTTP client throws for anything else, and a line break would start another header. */
private fun Map<String, String>.wellFormed() = filter { (name, value) ->
    name.isNotEmpty() && name.all { it in '!'..'~' && it != ':' } && value.all { it == '\t' || it in ' '..'~' }
}

/** Does what linked phones ask of the player, and tells them what it does. Begins to listen at once, on the main thread. */
class PhonePlayback(
    private val server: LinkServer,
    private val remote: PlayerRemote,
    private val playFromPhone: PlayFromPhone,
    private val navController: Navigation3Actions,
) {
    // Without the message, which can hold a title or a link
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e("PhonePlayback", "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly)
    private var opening: Job? = null

    /** Two for a moment, when a new activity starts before the old one has stopped. */
    private var activitiesInFront = 0

    init {
        scope.launch {
            server.messages.collect { from ->
                when (val message = from.message) {
                    is Play -> play(from.phoneId, message.request)
                    is Control -> {
                        if (message.action == LinkAction.Stop) opening?.cancel()
                        // On its own, so that a failure doesn't end the listening
                        launch { remote.control(message, navController.backStack.lastOrNull() as? VideoScreen) }
                    }

                    else -> Unit
                }
            }
        }
        scope.launch { server.joined.collect { server.send(PlayerState(remote.state.first()), it) } }
        scope.launch { states().collect { server.send(PlayerState(it)) } }
    }

    /** Episodes only open while the app is in front. One that is still being prepared when the user leaves it never does. */
    fun follow(lifecycle: Lifecycle) {
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    activitiesInFront++
                }

                override fun onStop(owner: LifecycleOwner) {
                    if (--activitiesInFront == 0) opening?.cancel()
                }
            }
        )
    }

    /** Only while a phone listens. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun states() = server.connected.map { it.isNotEmpty() }.distinctUntilChanged()
        .flatMapLatest { if (it) remote.state else emptyFlow() }

    /** Takes the place of an episode that is still being prepared. */
    private fun play(phoneId: String, request: LinkPlayRequest) {
        opening?.cancel()
        if (activitiesInFront == 0) return
        opening = scope.launch {
            playFromPhone.play(request, navController) { reason ->
                // Only to the phone that sent it. The others may not know about it.
                scope.launch { server.send(PlayFailed(reason?.take(MAX_TITLE) ?: "Playback failed", request.id?.asId()), phoneId) }
            }
        }
    }
}
