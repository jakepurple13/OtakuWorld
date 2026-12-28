package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.TestTv
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.Request
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** Over a real link. */
internal class TvLinkPlayerTest : TvLinkPlayerHarness() {

    private val secret = stream.copy(showTitle = "Secret show", itemUrl = "https://hoshi.example/secret")

    /** What the TV says once it plays [stream]. */
    private val playing = LinkPlayerState(
        showTitle = "Hoshi",
        episodeName = "Episode 1",
        posterUrl = "https://hoshi.example/hoshi.jpg",
        positionMs = 31_000,
        durationMs = 1_400_000,
        playing = true,
        tracks = listOf(CastTrack(0, "English", null, "source"), CastTrack(3, "Deutsch", null, "source")),
        activeTrackId = 3,
        volume = 0.5f,
        currentCue = "Hallo",
        canSetVolume = true,
    )
    private fun LinkPlayerState.of(request: LinkPlayRequest) = copy(requestId = request.id)

    /** An incognito title, or one that the TV doesn't know enough about yet. */
    private val untitled = playing.copy(showTitle = null, episodeName = null, posterUrl = null, currentCue = null)

    private fun get(url: String) = http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.string() else null }

    // region Sending

    @Test
    fun sends_the_original_link() = test {
        // Not needed for this
        wifi = null
        connect()
        val sent = cast(stream)
        assertEquals(
            LinkPlayRequest(
                showTitle = stream.showTitle,
                episodeName = stream.episodeName,
                posterUrl = stream.posterUrl,
                url = stream.url,
                mimeType = stream.mimeType,
                headers = stream.headers,
                subtitles = stream.subtitles,
                selectedSubtitle = 1,
                startPositionMs = 30_000,
                itemUrl = stream.itemUrl,
                episodeUrl = stream.episodeUrl,
                source = stream.source,
                incognito = false,
                id = assertNotNull(sent.id),
            ),
            sent,
        )
        assertNull(server.baseUrl)
        assertTrue(cast(stream).id != sent.id)
    }

    @Test
    fun serves_a_download() = test {
        val phone = connect()
        val video = folder.newFile("Episode 1.mp4").apply { writeText("the video") }
        val subtitle = folder.newFile("Episode 1.1.Deutsch.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nHallo\n") }
        val sent = cast(
            stream.copy(
                showTitle = "",
                url = video.path,
                mimeType = null,
                headers = emptyMap(),
                localFile = video,
                subtitles = listOf(
                    KmpSubtitle(folder.root.resolve("gone.srt").toURI().toString(), "English"),
                    KmpSubtitle(subtitle.toURI().toString(), "Deutsch"),
                ),
                subtitleOrigin = "downloaded",
            )
        )
        assertTrue(sent.url.startsWith(assertNotNull(server.baseUrl) + "/f/"), sent.url)
        assertEquals("the video", get(sent.url))
        assertEquals(listOf("Deutsch"), sent.subtitles.map { it.lang })
        assertEquals(0, sent.selectedSubtitle)
        assertTrue("Hallo" in assertNotNull(get(sent.subtitles.single().url)))
        assertEquals("downloaded", sent.subtitleOrigin)

        // Nothing of it is there afterwards
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        phone.send(PlayerState(null))
        player.untilEnded()
        assertNull(server.baseUrl)
    }

    @Test
    fun nothing_is_blocked() = test {
        connect()
        val video = stream.copy(url = "https://hoshi.example/1.mkv", mimeType = "video/x-matroska")
        assertEquals(CastCompat.Blocked, castCompatibility(video.url, video.mimeType))
        assertEquals(video.url, cast(video).url)
    }

    @Test
    fun what_can_not_be_sent() = test {
        assertIs<CastResult.Failed>(player.onMain { cast(stream) })
        val phone = connect()
        val before = player.state.value
        // More than fits into a message
        assertIs<CastResult.Failed>(player.onMain { cast(stream.copy(url = "https://hoshi.example/" + "a".repeat(200_000))) })
        assertEquals(before, player.state.value)
        wifi = null
        val video = folder.newFile("Episode 1.mp4")
        assertEquals(CastResult.NoWifi, player.onMain { cast(stream.copy(url = video.path, localFile = video)) })
        assertEquals(before, player.state.value)
        assertEquals(emptyList(), started.toList())
        // The link still works
        phone.send(PlayerState(playing))
        player.until { it.showTitle == "Hoshi" }
    }

    @Test
    fun every_control() = test {
        val phone = connect()
        phone.send(PlayerState(playing.copy(playing = false)))
        player.until { it.durationMs > 0 }
        player.onMain {
            togglePlay()
            seekTo(100_000)
            // Two quick taps are two jumps
            seekBy(15_000)
            seekBy(15_000)
            seekBy(-900_000)
            seekTo(9_000_000)
            selectTrack(3)
            selectTrack(null)
            setVolume(0.7f)
            setVolume(Float.NaN)
            setVolume(1.5f)
        }
        val seeks = listOf(100_000L, 115_000, 130_000, 0, 1_400_000).map { Control(LinkAction.SeekTo, positionMs = it) }
        val expected = listOf(Control(LinkAction.TogglePlay)) + seeks + Control(LinkAction.SelectTrack, trackId = 3) +
            Control(LinkAction.SelectTrack) + Control(LinkAction.SetVolume, volume = 0.7f) + Control(LinkAction.SetVolume, volume = 1f)
        assertEquals(expected, expected.map { receive() })

        // The TV doesn't seek either without a length
        phone.send(PlayerState(playing.copy(playing = false, durationMs = 0)))
        player.until { it.durationMs == 0L }
        player.onMain {
            seekBy(15_000)
            stop()
        }
        assertEquals(Control(LinkAction.Stop), receive())
        player.untilEnded()
    }

    /** What it says every second can have been on its way already. */
    @Test
    fun a_jump_is_kept_until_the_tv_answers() = test {
        val phone = connect()
        val paused = playing.copy(playing = false)
        phone.send(PlayerState(paused))
        player.until { it.durationMs > 0 }
        player.onMain { seekTo(600_000) }
        phone.send(PlayerState(paused.copy(positionMs = 32_000, volume = 0.6f)))
        assertEquals(600_000, player.until { it.volume == 0.6f }.positionMs)
        // The next jump starts from there too
        player.onMain { seekBy(10_000) }
        assertEquals(Control(LinkAction.SeekTo, positionMs = 600_000), receive())
        assertEquals(Control(LinkAction.SeekTo, positionMs = 610_000), receive())
        phone.send(PlayerState(paused.copy(positionMs = 610_200)))
        player.until { it.positionMs == 610_200L }
        // Somebody uses the TV's own remote
        phone.send(PlayerState(paused.copy(positionMs = 5_000)))
        player.until { it.positionMs == 5_000L }
        // Another episode has a position of its own
        player.onMain { seekTo(600_000) }
        phone.send(PlayerState(paused.copy(positionMs = 0, episodeName = "Episode 2")))
        assertEquals(0, player.until { it.episodeName == "Episode 2" }.positionMs)
    }

    @Test
    fun a_pause_during_a_jump() = test {
        val phone = connect()
        phone.send(PlayerState(playing))
        player.until { it.playing }
        player.onMain { seekTo(600_000) }
        // Before the TV has jumped
        phone.send(PlayerState(playing.copy(positionMs = 32_000, playing = false)))
        val paused = player.until { !it.playing }.positionMs
        assertTrue(paused in 600_000..605_000, "it is at $paused")
        phone.send(PlayerState(playing.copy(positionMs = 600_300, playing = false)))
        player.until { it.positionMs == 600_300L }
    }

    @Test
    fun the_answer_to_the_jump_before() = test {
        val phone = connect()
        val paused = playing.copy(playing = false)
        phone.send(PlayerState(paused))
        player.until { it.durationMs > 0 }
        player.onMain {
            seekTo(600_000)
            seekTo(700_000)
        }
        phone.send(PlayerState(paused.copy(positionMs = 600_000, volume = 0.6f)))
        assertEquals(700_000, player.until { it.volume == 0.6f }.positionMs)
        phone.send(PlayerState(paused.copy(positionMs = 700_100)))
        player.until { it.positionMs == 700_100L }
    }

    @Test
    fun a_tv_that_is_lost_during_a_jump() = test {
        val phone = connect()
        phone.send(PlayerState(playing.copy(playing = false)))
        player.until { it.durationMs > 0 }
        player.onMain { seekTo(600_000) }
        tv.stop()
        assertEquals(600_000, player.until { it.isLost }.positionMs)
        // What it said before the jump doesn't bring it back, also when the time for the jump is over
        assertNull(withTimeoutOrNull(2_500) { player.until { !it.isLost || it.positionMs != 600_000L } })
        tv.start()
        finder.tvs.value = listOf(tv.open)
        tv.phones.first { it.isNotEmpty() && it.last() !== phone }.last().send(PlayerState(playing.copy(playing = false, positionMs = 40_000)))
        assertEquals(40_000, player.until { !it.isLost && it.positionMs != 600_000L }.positionMs)
    }

    @Test
    fun a_jump_that_the_tv_does_not_do() = test {
        val phone = connect()
        phone.send(PlayerState(playing.copy(playing = false)))
        player.until { it.durationMs > 0 }
        player.onMain { seekTo(600_000) }
        player.until { it.positionMs == 600_000L }
        player.until { it.positionMs == 31_000L }
    }

    // endregion

    // region Following

    @Test
    fun follows_the_tv() = test {
        val phone = connect()
        val paused = playing.copy(playing = false)
        phone.send(PlayerState(paused))
        val expected = CastUiState(
            connection = CastConnection.Connected,
            deviceName = "Living room",
            showTitle = "Hoshi",
            episodeName = "Episode 1",
            posterUrl = paused.posterUrl,
            positionMs = 31_000,
            durationMs = 1_400_000,
            playing = false,
            tracks = paused.tracks,
            activeTrackId = 3,
            volume = 0.5f,
            currentCue = "Hallo",
            canSetVolume = true,
            canStyleSubtitles = false,
        )
        assertEquals(expected, player.until { it.showTitle != null })

        phone.send(PlayerState(playing.copy(canSetVolume = false)))
        val moved = player.until { it.playing && it.positionMs > 31_000 }
        assertEquals(expected.copy(playing = true, canSetVolume = false, positionMs = moved.positionMs), moved)
        assertTrue(moved.positionMs < 91_000)
        // But not past the end
        phone.send(PlayerState(playing.copy(positionMs = 1_399_990)))
        player.until { it.positionMs == 1_400_000L }

        phone.send(PlayerState(paused.copy(positionMs = 40_000)))
        player.until { it.positionMs == 40_000L && !it.playing }
    }

    @Test
    fun a_tv_that_is_connected_already() = test {
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        player.onMain { }
        link.setForeground(true)
        tv.phones.first { it.isNotEmpty() }.single().send(PlayerState(playing.copy(playing = false)))
        // Nothing shows before it is chosen
        link.status.first { it is LinkStatus.Connected }
        assertEquals(CastConnection.Disconnected, player.state.value.connection)
        player.onMain {
            choose(tv.id)
            assertTrue(state.value.connection == CastConnection.Connecting || state.value.connection == CastConnection.Connected)
            assertEquals("Living room", state.value.deviceName)
        }
        player.until { it.showTitle == "Hoshi" }
        assertEquals(1, tv.attempts.value)
    }

    @Test
    fun a_lost_tv() = test {
        val phone = connect()
        val sent = cast(stream)
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }

        tv.stop()
        finder.tvs.value = emptyList()
        val lost = player.until { it.isLost }
        assertEquals(CastConnection.Connected, lost.connection)
        assertEquals("Hoshi", lost.showTitle)
        assertFalse(lost.playing)
        // It is still announced, so it is tried again and again
        untilError()
        val searches = finder.started.get()
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        finder.tvs.value = listOf(OpenTv(tv.id, tv.name, "127.0.0.1", port))
        while (finder.started.get() < searches + 4) finder.searches.first { it == 1 }
        assertEquals(listOf("Disconnected from TV"), errors.toList())
        assertIs<CastResult.Failed>(player.onMain { cast(stream) })

        tv.start()
        finder.tvs.value = listOf(tv.open)
        player.until { !it.isLost }
        tv.phones.first { it.isNotEmpty() }.single().send(PlayerState(playing.of(sent).copy(positionMs = 700_000, playing = false)))
        assertEquals("Hoshi", player.until { it.positionMs == 700_000L }.showTitle)
        assertEquals(listOf("Disconnected from TV"), errors.toList())

        tv.stop()
        player.until { it.isLost }
        while (errors.size < 2) player.until { it.isLost }
        assertEquals(List(2) { "Disconnected from TV" }, errors.toList())
    }

    @Test
    fun the_tv_stopped_by_itself() = test {
        val phone = connect()
        // Nothing plays there yet
        phone.send(PlayerState(null))
        val sent = cast(stream)
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        phone.send(PlayerState(null))
        player.untilEnded()
        // It never comes back by itself
        phone.send(PlayerState(playing))
        phone.send(PlayFailed("later", sent.id))
        untilError()
        assertEquals(CastConnection.Disconnected, player.state.value.connection)
        player.onMain { choose(tv.id) }
        player.until { it.playing }
    }

    @Test
    fun it_stopped_while_it_was_lost() = test {
        val phone = connect()
        phone.send(PlayerState(playing))
        player.until { it.playing }
        tv.stop()
        player.until { it.isLost }
        tv.start()
        finder.tvs.value = listOf(tv.open)
        tv.phones.first { it.isNotEmpty() && it.single() !== phone }.single().send(PlayerState(null))
        player.untilEnded()
    }

    // endregion

    // region The episode from this phone

    @Test
    fun an_episode_that_the_tv_still_prepares() = test {
        val phone = connect()
        val old = playing.copy(showTitle = "Lantern Road", episodeName = "Episode 9", positionMs = 500_000)
        phone.send(PlayerState(old))
        player.until { it.showTitle == "Lantern Road" }
        val sent = cast(stream)
        assertPrepares()
        // The old one plays on, and then is gone
        phone.send(PlayerState(old.copy(positionMs = 501_000)))
        phone.send(PlayerState(null))
        player.onMain {
            togglePlay()
            seekBy(15_000)
            selectTrack(null)
            setVolume(0.3f)
        }
        assertEquals(Control(LinkAction.SetVolume, volume = 0.3f), receive())
        assertPrepares()
        // The TV doesn't know yet whether it may say what it is
        phone.send(PlayerState(LinkPlayerState(durationMs = 1_400_000, volume = 0.4f).of(sent)))
        assertFalse(player.until { it.durationMs > 0 }.isOpening)
        assertEquals("Hoshi" to "Episode 1", player.state.value.run { showTitle to episodeName })
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing && it.showTitle == "Hoshi" }
        player.onMain { togglePlay() }
        assertEquals(Control(LinkAction.TogglePlay), receive())
    }

    private fun assertPrepares() = with(player.state.value) {
        assertEquals(CastConnection.Connected, connection)
        assertEquals("Hoshi", showTitle)
        assertEquals("Episode 1", episodeName)
        assertEquals(30_000, positionMs)
        assertEquals(0, durationMs)
        assertFalse(playing)
        assertTrue(isOpening)
    }

    @Test
    fun an_episode_that_never_opens() = test {
        val player = player(openingTime = 300.milliseconds)
        connect(player)
        cast(stream, player)
        player.untilEnded()
        untilError()
        assertEquals(listOf("Couldn't play on TV"), errors.toList())
        assertLetGo(player)
    }

    @Test
    fun another_phone_was_faster() = test {
        val player = player(openingTime = 300.milliseconds)
        val phone = connect(player)
        cast(stream, player)
        phone.send(PlayerState(playing.copy(showTitle = "Lantern Road")))
        assertTrue(player.until { it.playing }.showTitle == "Lantern Road")
        // Even if it is a secret one, which has no title
        cast(stream, player)
        phone.send(PlayerState(untitled))
        assertNull(player.until { it.playing }.showTitle)
        assertEquals(emptyList(), errors.toList())
    }

    @Test
    fun another_phone_takes_over() = test {
        for (request in listOf(stream, secret)) {
            val phone = connect()
            val video = folder.newFile().apply { writeText("the video") }
            val sent = cast(request.copy(url = video.path, localFile = video))
            phone.send(PlayerState((if (request === stream) playing else untitled).of(sent)))
            player.until { it.playing && it.showTitle == request.showTitle }
            assertNotNull(server.baseUrl)
            phone.send(PlayerState(playing.copy(episodeName = "Episode 2")))
            assertEquals("Hoshi", player.until { it.episodeName == "Episode 2" }.showTitle)
            assertNull(server.baseUrl)
            assertLetGo()
            assertTrue(sent.url.startsWith("http"))
            player.onMain { stop() }
            assertEquals(Control(LinkAction.Stop), receive())
            disconnect()
        }
    }

    @Test
    fun incognito() = test {
        val phone = connect()
        val sent = cast(secret)
        assertTrue(sent.incognito)
        phone.send(PlayerState(untitled.of(sent)))
        val shown = player.until { it.playing }
        assertEquals("Secret show", shown.showTitle)
        assertEquals("Episode 1", shown.episodeName)
        assertEquals(secret.posterUrl, shown.posterUrl)
        // The next one is of the same show, but the TV doesn't say which one
        phone.send(PlayerState(untitled.of(sent).copy(isNext = true, volume = 0.6f)))
        val next = player.until { it.volume == 0.6f }
        assertEquals(listOf("Secret show", null, secret.posterUrl), listOf(next.showTitle, next.episodeName, next.posterUrl))
        assertKept(phone, sent)
        // Another one that has no title either, but wasn't sent from here
        phone.send(PlayerState(untitled.copy(volume = 0.7f)))
        assertNull(player.until { it.volume == 0.7f }.showTitle)
        assertLetGo()

        assertTrue(cast(stream.copy(source = "Secret source")).incognito)
        assertFalse(cast(stream.copy(itemUrl = null, source = null)).incognito)
        // It can't be found out
        isIncognito = { error("The database is locked") }
        assertTrue(cast(stream).incognito)
    }

    @Test
    fun incognito_after_incognito() = test {
        val phone = connect()
        phone.send(PlayerState(untitled))
        player.until { it.playing }
        val sent = cast(secret)
        // Still the one before
        phone.send(PlayerState(untitled.copy(volume = 0.1f)))
        player.until { it.volume == 0.1f }
        assertFalse(player.state.value.playing)
        phone.send(PlayerState(untitled.of(sent)))
        assertEquals("Secret show", player.until { it.playing }.showTitle)
    }

    // The TV's own list says incognito
    @Test
    fun a_tv_that_does_not_say_what_it_plays() = test {
        val phone = connect()
        val video = folder.newFile("Episode 1.mp4").apply { writeText("the video") }
        val sent = cast(stream.copy(url = video.path, localFile = video))
        phone.send(PlayerState(untitled.of(sent)))
        assertEquals("Hoshi", player.until { it.playing }.showTitle)
        assertEquals("the video", get(sent.url))
        assertKept(phone, sent)
    }

    @Test
    fun the_tv_goes_on_to_the_next_episode() = test {
        val phone = connect()
        val sent = cast(stream)
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        phone.send(PlayerState(playing.of(sent).copy(episodeName = "Episode 2", durationMs = 900_000, isNext = true)))
        assertEquals("Hoshi", player.until { it.episodeName == "Episode 2" }.showTitle)
        assertKept(phone, sent)
        assertEquals("Living room", session)
        // From a page of the TV, with the same names
        phone.send(PlayerState(playing.copy(volume = 0.9f)))
        player.until { it.volume == 0.9f }
        assertLetGo()
        assertNull(session)
    }

    /** Casts a new file, and waits until the TV plays it. */
    private suspend fun playDownload(phone: LinkChannel): LinkPlayRequest {
        val video = folder.newFile().apply { writeText("the video") }
        val sent = cast(stream.copy(url = video.path, localFile = video))
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        return sent
    }

    @Test
    fun a_late_failure_of_the_episode_before() = test {
        val phone = connect()
        val first = playDownload(phone)
        val video = folder.newFile().apply { writeText("the second video") }
        val second = cast(stream.copy(episodeName = "Episode 2", url = video.path, localFile = video))
        phone.send(PlayFailed("Source error", first.id))
        phone.send(PlayFailed("from an older TV"))
        phone.send(PlayerState(playing.of(second).copy(episodeName = "Episode 2")))
        player.until { it.playing && it.episodeName == "Episode 2" }
        assertEquals("the second video", get(second.url))
        assertKept(phone, second)
        assertEquals(emptyList(), errors.toList())
    }

    @Test
    fun the_episode_before_goes_on_if_the_new_one_can_not_be_sent() = test {
        val phone = connect()
        val first = playDownload(phone)
        assertIs<CastResult.Failed>(player.onMain { cast(stream.copy(url = "https://hoshi.example/" + "a".repeat(200_000))) })
        assertEquals("the video", get(first.url))
        assertKept(phone, first)
        // Its failures are heard again
        phone.send(PlayFailed("Source error", first.id))
        untilError()
    }

    @Test
    fun the_episode_before_goes_on_if_the_tv_refuses_the_new_one() = test {
        val phone = connect()
        val first = playDownload(phone)
        val second = cast(stream.copy(episodeName = "Episode 2"))
        phone.send(PlayFailed("The TV can't open this link", second.id))
        assertEquals("Episode 1", player.until { it.playing }.episodeName)
        assertEquals("the video", get(first.url))
        assertKept(phone, first)
        assertEquals("Living room", session)
    }

    /** Lets a cast of a file wait, until this is called. */
    private suspend fun castThatWaits(meanwhile: suspend () -> Unit): CastResult {
        val isAsked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Boolean>()
        isIncognito = {
            isAsked.complete(Unit)
            answer.await()
        }
        val video = folder.newFile()
        val result = scope.async { player.onMain { cast(stream.copy(url = video.path, localFile = video)) } }
        isAsked.await()
        assertNotNull(server.baseUrl)
        meanwhile()
        answer.complete(false)
        return result.await()
    }

    @Test
    fun a_tv_that_is_lost_while_a_cast_is_prepared() = test {
        connect()
        val result = castThatWaits {
            disconnect()
            player.until { it.isLost }
        }
        assertIs<CastResult.Failed>(result)
        assertNull(server.baseUrl)
    }

    @Test
    fun stopped_while_a_cast_is_prepared() = test {
        connect()
        val result = castThatWaits { player.onMain { stop() } }
        assertNull(result.errorMessage())
        assertTrue(result != CastResult.Started)
        assertNull(server.baseUrl)
    }

    @Test
    fun the_volume_is_the_tvs_own() = test {
        val phone = connect()
        assertFalse(player.state.value.canSetVolume)
        // Nothing plays there, so it still doesn't say
        phone.send(PlayerState(null))
        cast(stream)
        assertFalse(player.state.value.canSetVolume)
        phone.send(PlayerState(playing.copy(showTitle = "Lantern Road", volume = 0.4f)))
        player.until { it.volume == 0.4f && it.canSetVolume }
        assertPrepares()
    }

    @Test
    fun an_episode_that_fails() = test {
        val failed = "Couldn't play on TV: Source error"
        // The end of the page can come before the reason or after it
        for (isFirst in listOf(true, false)) {
            val phone = connect()
            val sent = cast(stream)
            phone.send(PlayerState(playing.of(sent).copy(playing = false)))
            player.until { it.durationMs > 0 }
            errors.clear()
            if (isFirst) phone.send(PlayFailed("Source error", sent.id))
            phone.send(PlayerState(null))
            if (!isFirst) phone.send(PlayFailed("Source error", sent.id))
            player.untilEnded()
            untilError()
            assertEquals(listOf(failed), errors.toList())
            disconnect()
        }
    }

    @Test
    fun an_episode_that_the_tv_refuses() = test {
        val phone = connect()
        phone.send(PlayerState(playing.copy(showTitle = "Lantern Road")))
        player.until { it.playing }
        val sent = cast(stream)
        assertPrepares()
        phone.send(PlayFailed("The TV can't open this link", sent.id))
        // The one before goes on
        assertEquals("Lantern Road", player.until { it.playing }.showTitle)
        assertEquals(listOf("Couldn't play on TV: The TV can't open this link"), errors.toList())
        assertLetGo()
    }

    /** Casts [stream] to a TV that has said its [answer] before the cast knows that it was sent. */
    private suspend fun castThatIsAnsweredFirst(answer: suspend (LinkPlayRequest) -> Unit): CastResult {
        val rest = Channel<Runnable>(Channel.UNLIMITED)
        val held = object : CoroutineDispatcher() {
            // The state changes right before it is sent
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                if (player.state.value.showTitle == stream.showTitle) rest.trySend(block) else main.dispatch(context, block)
            }
        }
        val result = scope.async(held) { player.cast(stream) }
        answer(received())
        untilError()
        player.onMain { }
        scope.launch(main) { for (block in rest) block.run() }
        return result.await()
    }

    @Test
    fun an_episode_that_is_refused_before_it_counts_as_sent() = test {
        val phone = connect()
        val old = playing.copy(showTitle = "Lantern Road")
        // What the TV plays before, and what it says about it in the meantime
        val cases = listOf<Pair<LinkPlayerState?, List<LinkMessage>>>(
            null to emptyList(),
            null to listOf(PlayerState(null)),
            old to listOf(PlayerState(null)),
        )
        for ((before, meanwhile) in cases) {
            errors.clear()
            if (before != null) {
                phone.send(PlayerState(before))
                player.until { it.showTitle == before.showTitle }
            }
            val result = castThatIsAnsweredFirst { sent ->
                meanwhile.forEach { phone.send(it) }
                phone.send(PlayFailed("The TV can't open this link", sent.id))
            }
            // As if it was refused later
            assertEquals(CastResult.Started, result)
            assertEquals(CastConnection.Disconnected, player.state.value.connection)
            assertEquals(listOf("Couldn't play on TV: The TV can't open this link"), errors.toList())
            assertEquals(emptyList(), started.toList())
            assertNull(server.baseUrl)
            player.onMain { choose(tv.id) }
            player.until { it.connection == CastConnection.Connected }
        }
        assertLetGo()
    }

    // endregion

    // region The session

    /** The connection stays without the app. */
    private suspend fun assertKept(phone: LinkChannel, sent: LinkPlayRequest, player: TvLinkPlayer = this.player) {
        val attempts = tv.attempts.value
        link.setForeground(false)
        repeat(5) { round ->
            phone.send(PlayerState(untitled.of(sent).copy(volume = round / 10f)))
            player.until { it.volume == round / 10f }
        }
        link.setForeground(true)
        assertEquals(attempts, tv.attempts.value)
    }

    /** It ends without the app, and there is a new one afterwards. */
    private suspend fun assertLetGo(player: TvLinkPlayer = this.player) {
        link.setForeground(false)
        link.status.first { it is LinkStatus.Off }
        link.setForeground(true)
        link.status.first { it is LinkStatus.Connected }
        player.until { !it.isLost }
    }

    private suspend fun disconnect() {
        tv.stop()
        finder.tvs.value = emptyList()
        tv.phones.first { it.isEmpty() }
        link.status.first { it !is LinkStatus.Connected }
    }

    @Test
    fun it_is_kept_while_it_plays_for_this_phone() = test {
        val phone = connect()
        assertEquals(emptyList(), started.toList())
        val sent = cast(stream)
        assertEquals(listOf("Living room"), started.toList())
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        link.setForeground(false)
        phone.send(PlayerState(playing.of(sent).copy(positionMs = 800_000)))
        player.until { it.positionMs >= 800_000 }
        phone.send(PlayerState(null))
        player.untilEnded()
        assertNull(session)
        link.status.first { it is LinkStatus.Off }
        tv.phones.first { it.isEmpty() }
    }

    @Test
    fun what_the_tv_plays_itself_is_not_kept() = test {
        val phone = connect()
        phone.send(PlayerState(playing))
        player.until { it.playing }
        link.setForeground(false)
        tv.phones.first { it.isEmpty() }
        player.until { it.isLost }
        link.setForeground(true)
        player.until { !it.isLost }
        // The user left, not the TV
        assertEquals(emptyList(), errors.toList())
    }

    @Test
    fun a_tv_that_is_gone_for_long() = test {
        val player = player(goneFor = 300.milliseconds)
        val phone = connect(player)
        val sent = cast(stream, player)
        phone.send(PlayerState(playing.of(sent)))
        player.until { it.playing }
        tv.stop()
        player.until { it.isLost }
        // With the app open, the user can end it
        val searches = finder.started.get()
        while (finder.started.get() < searches + 12) finder.searches.first { it == 1 }
        assertTrue(player.state.value.isLost)
        link.setForeground(false)
        player.untilEnded()
        link.status.first { it is LinkStatus.Off }
        finder.searches.first { it == 0 }
    }

    @Test
    fun a_tv_that_does_not_answer() = test {
        val player = player(patience = 300.milliseconds)
        tv.start()
        tvs.add(tv.linked)
        player.onMain {
            choose(tv.id)
            assertEquals(CastConnection.Connecting, state.value.connection)
        }
        player.untilEnded()
        untilError()
        assertEquals(listOf("Couldn't connect to the TV"), errors.toList())
        assertNull(link.chosen.value)
    }

    @Test
    fun a_tv_that_refuses() = test {
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        tv.refusal = LinkRefusal.NotPaired
        player.onMain { }
        link.setForeground(true)
        link.status.first { it is LinkStatus.Refused }
        // That was before
        tv.refusal = null
        player.onMain { choose(tv.id) }
        player.until { it.connection == CastConnection.Connected }
        tv.refusal = LinkRefusal.NotPaired
        tv.phones.value.single().close()
        player.untilEnded()
        // After the loss of the connection
        while (errors.size < 2) yield()
        assertEquals(listOf("Disconnected from TV", "This TV doesn't know this phone anymore. Scan its code again."), errors.toList())
    }

    @Test
    fun another_tv() = test {
        val phone = connect()
        phone.send(PlayerState(playing))
        player.until { it.playing }
        val seen = CopyOnWriteArrayList<CastConnection>()
        scope.launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { player.state.collect { seen += it.connection } }
        connect(tv = bedroom)
        player.until { it.deviceName == "Bedroom" && it.connection == CastConnection.Connected }
        assertNull(player.state.value.showTitle)
        // Never a moment in which Chromecast would be used
        assertFalse(CastConnection.Disconnected in seen, "$seen")
        // Not stopped: only its remote is gone
        assertTrue(tv.received.isEmpty)

        tvs.remove("bedroom")
        player.untilEnded()
    }

    @Test
    fun open_tvs() = test {
        connect()
        assertEquals(listOf("living-room"), player.knownTvs.first { it.isNotEmpty() }.map { it.deviceId })
        assertEquals(listOf("living-room"), player.openTvs.first { it.isNotEmpty() }.map { it.deviceId })
    }

    // endregion

    @Test
    fun serves_at_a_new_address() = test {
        connect()
        val video = folder.newFile("Episode 1.mp4").apply { writeText("the video") }
        val download = stream.copy(url = video.path, localFile = video, subtitles = emptyList())
        assertTrue(cast(download).url.startsWith("http://127.0.0.1:"))
        // Another name for the same computer, in place of its next address
        wifi = "localhost"
        val moved = cast(download)
        assertTrue(moved.url.startsWith("http://localhost:"), moved.url)
        assertEquals("the video", get(moved.url))
        // The same one goes on, and so it does while none is known
        cast(download)
        wifi = null
        cast(download)
        assertEquals("the video", get(moved.url))
    }

    // region Until the TV shows it

    /** What came of playing [stream], once the TV has done [answer]. */
    private suspend fun played(
        player: TvLinkPlayer = this.player,
        tv: TestTv = this.tv,
        answer: suspend (LinkPlayRequest) -> Unit = {},
    ): CastResult {
        val result = scope.async { player.onMain { play(stream) } }
        answer(received(tv))
        return result.await()
    }

    @Test
    fun plays_until_the_tv_shows_it() = test {
        val phone = connect()
        assertFalse(player.hasOwn)
        val result = scope.async { player.onMain { play(stream) } }
        val sent = received()
        assertTrue(player.hasOwn)
        // It still says what was there before
        phone.send(PlayerState(untitled.copy(volume = 0.7f)))
        player.until { it.volume == 0.7f }
        player.onMain { }
        assertFalse(result.isCompleted)
        phone.send(PlayerState(playing.of(sent)))
        assertEquals(CastResult.Started, result.await())
        assertTrue(player.state.value.playing)
    }

    @Test
    fun a_refusal_is_told_once() = test {
        val phone = connect()
        assertEquals(CastResult.Cancelled, played { phone.send(PlayFailed("The TV can't open this link", it.id)) })
        untilError()
        assertEquals(listOf("Couldn't play on TV: The TV can't open this link"), errors.toList())
        assertFalse(player.hasOwn)
    }

    @Test
    fun a_tv_that_does_not_open_it() = test {
        val player = player(openingTime = 100.milliseconds)
        connect(player)
        assertEquals(CastResult.Cancelled, played(player))
        untilError()
        assertEquals(listOf("Couldn't play on TV"), errors.toList())

        connect(player, bedroom).send(PlayerState(playing.copy(showTitle = "Lantern Road")))
        player.until { it.playing }
        assertEquals(CastResult.Failed("The TV plays something else"), played(player, bedroom))
        assertFalse(player.hasOwn)
    }

    @Test
    fun stopping_ends_the_wait() = test {
        connect()
        assertEquals(CastResult.Cancelled, played { player.onMain { stop() } })
    }

    @Test
    fun leaving_does_not_stop_the_tv() = test {
        val phone = connect()
        cast(stream).let { phone.send(PlayerState(playing.of(it))) }
        player.until { it.playing }
        player.onMain { leave() }
        assertEquals(CastConnection.Disconnected, player.state.value.connection)
        assertFalse(player.hasOwn)
        link.send(SetupEnd)
        assertEquals(SetupEnd, receive())
    }

    // endregion

    @Test
    fun a_request_does_not_tell_what_is_watched() {
        val request = stream.copy(localFile = File("/videos/Hoshi 1.mp4"))
        assertEquals("CastRequest(isLocal=true, subtitles=2)", request.toString())
    }
}
