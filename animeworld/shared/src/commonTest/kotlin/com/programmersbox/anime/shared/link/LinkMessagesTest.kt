package com.programmersbox.anime.shared.link

import com.programmersbox.anime.shared.cast.CastTrack
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkMessagesTest {

    private val request = LinkPlayRequest(
        showTitle = "葬送のフリーレン",
        episodeName = "第1話「冒険の終わり」",
        posterUrl = null,
        url = "https://cdn.example/master.m3u8?sig=a&b=c",
        mimeType = "application/x-mpegURL",
        headers = mapOf("Referer" to "https://example.com/", "Cookie" to "session=hidden-cookie"),
        subtitles = listOf(KmpSubtitle("https://cdn.example/ja.vtt", "日本語", mapOf("Referer" to "https://example.com/"))),
        selectedSubtitle = 0,
        startPositionMs = 61_000,
        itemUrl = "https://example.com/frieren",
        episodeUrl = "https://example.com/frieren/1",
        source = "ExampleSource",
        incognito = true,
        id = "request-1",
    )

    private val offer = SetupOffer(
        backupKeys = setOf("favorites.json", "lists.json"),
        backupBytes = 5_000_000_000,
        continueWatching = listOf(ContinueRow("item", "source", "葬送のフリーレン", "image", "episode", "第1話", 1, 2, 3)),
        repos = emptyList(),
        extensions = listOf(LinkExtension("com.example.extension", "Example")),
        sync = LinkSync(
            projectUrl = "https://project.supabase.co",
            anonKey = "hidden-anon-key",
            pollIntervalMs = 300_000,
            maxRetries = 5,
            initialBackoffMs = 1_000,
            maxBackoffMs = 30_000,
            email = "me@example.com",
            password = "hidden-password",
        ),
    )

    private val everyKind = listOf(
        PairRequest("hidden-code", "Pixel"),
        PairRequest("hidden-code", "Pixel", takesBackups = true),
        Login("hidden-token"),
        Login("hidden-token", takesBackups = true),
        MatchRequest("MacBook"),
        MatchConfirmed,
        Play(request),
        Control(LinkAction.TogglePlay),
        Control(LinkAction.SeekTo, positionMs = 90_000),
        Control(LinkAction.SelectTrack, trackId = 3),
        Control(LinkAction.SetVolume, volume = 0.5f),
        Control(LinkAction.Stop),
        TypeText(4, "hidden-text", done = true, change = 3),
        TypeText(4, null, done = true),
        SetupStart(offer),
        SetupStart(offer.copy(sync = null)),
        SetupData(ByteArray(SetupData.MAX_BYTES) { it.toByte() }),
        SetupEnd,
        SetupPassword("hidden-password", id = 7),
        Welcome("Living room"),
        Welcome("Living room", token = "hidden-token"),
        Welcome("Living room", token = "hidden-token", tvId = "living-room"),
        PlayerState(null),
        PlayerState(
            LinkPlayerState(
                showTitle = "葬送のフリーレン",
                positionMs = 5,
                durationMs = 10,
                playing = true,
                tracks = listOf(CastTrack(1, "日本語", null, "source")),
                activeTrackId = 1,
                volume = 0.3f,
                currentCue = "こんにちは",
                canSetVolume = true,
                requestId = "request-1",
                isNext = true,
            )
        ),
        PlayFailed("Couldn't play https://cdn.example/master.m3u8", "request-1"),
        Typing(null),
        Typing(TypingField(4, "Password", "hidden-text", isPassword = true)),
        SetupProgress(emptyList()),
        SetupProgress(SetupKind.entries.zip(SetupStatus.entries).map { (kind, status) -> SetupStep(kind, status, "3 of 5") }),
        SetupProgress(emptyList(), isOver = true),
        SetupRefused(LinkRefusal.Busy),
        BackupStart(7, "animeworld-tv-2026-12-26.zip", 5_000_000_000),
        BackupData(ByteArray(BackupData.MAX_BYTES) { it.toByte() }),
        BackupEnd(7),
    ) + BackupStatus.entries.map { BackupReply(7, it, received = 65_536) }

    @Test
    fun every_message_survives_the_trip() {
        everyKind.forEach { assertEquals(it, decodeLinkMessage(it.encode())) }
    }

    // It goes over the network as its ordinal
    @Test
    fun the_order_of_the_refusals_stays() {
        assertEquals(listOf("PhoneTooOld", "TvTooOld", "NotPaired", "CodeExpired", "Busy", "InUse"), LinkRefusal.entries.map { it.name })
    }

    @Test
    fun an_unknown_message_is_skipped() {
        assertNull(decodeLinkMessage("""{"type":"Teleport","where":"kitchen"}""".encodeToByteArray()))
        assertNull(decodeLinkMessage("""{"type":"Control","action":"Rewind"}""".encodeToByteArray()))
    }

    // What the TV restores, whatever a phone sends
    @Test
    fun the_parts_of_a_setup() {
        val incognito = "incognito_sources.json"
        assertEquals(
            setOf("source_order.json", "skipped_update_sources.json", incognito),
            setupKeys(setOf(SetupPart.Extensions)),
        )
        assertEquals(
            setOf("favorites.json", "lists.json", "notes.json", "bookmarks.json", "notifications.json", incognito),
            setupKeys(setOf(SetupPart.Library)),
        )
        assertEquals(
            setOf("chapters_watched.json", "recently_viewed.json", "history.json", "heat_map.json", incognito),
            setupKeys(setOf(SetupPart.History)),
        )
        assertEquals(emptySet(), setupKeys(setOf(SetupPart.Sync)))
        assertEquals(12, setupKeys(SetupPart.entries.toSet()).size)
    }

    // An older phone doesn't say that it takes backups, and an older TV doesn't care
    @Test
    fun an_older_app_on_the_other_side() {
        assertEquals(Login("t", takesBackups = false), decodeLinkMessage("""{"type":"Login","token":"t"}""".encodeToByteArray()))
        assertEquals(
            PairRequest("1", "Pixel", takesBackups = false),
            decodeLinkMessage("""{"type":"PairRequest","code":"1","phoneName":"Pixel"}""".encodeToByteArray()),
        )
        assertEquals("""{"type":"Login","token":"t"}""", Login("t").encode().decodeToString())
        assertEquals(
            Welcome("Living room", "t", tvId = null),
            decodeLinkMessage("""{"type":"Welcome","tvName":"Living room","token":"t"}""".encodeToByteArray()),
        )
    }

    @Test
    fun an_unknown_field_is_ignored() {
        assertEquals(Login("t"), decodeLinkMessage("""{"type":"Login","token":"t","since":{"a":[1]}}""".encodeToByteArray()))
    }

    @Test
    fun a_request_with_an_unknown_field() {
        val text = Play(request).encode().decodeToString()
        val more = text.replace("\"headers\":", "\"sourceHeaders\":{\"Cookie\":\"a\"},\"headers\":")
        assertTrue(more != text)
        assertEquals(Play(request), decodeLinkMessage(more.encodeToByteArray()))
    }

    @Test
    fun a_password_from_another_version() {
        fun read(fields: String) = decodeLinkMessage("""{"type":"SetupPassword"$fields}""".encodeToByteArray())
        assertEquals(SetupPassword("p", id = 3), read(""","password":"p","id":3,"hint":["new"]"""))
        assertEquals(SetupPassword("p", id = 0), read(""","password":"p""""))
        assertNull(read(""","id":3"""))
    }

    @Test
    fun what_is_not_a_message_decodes_to_null() {
        listOf("", "{}", "[", "null", "\u0000", """{"type":"Login"}""", """{"type":"SetupData","bytes":"%%%"}""").forEach {
            assertNull(decodeLinkMessage(it.encodeToByteArray()), it)
        }
        assertNull(decodeLinkMessage(byteArrayOf(-1, -2, -3)))
    }

    @Test
    fun a_full_piece_of_a_backup_fits_a_frame() {
        assertFailsWith<IllegalArgumentException> { SetupData(ByteArray(SetupData.MAX_BYTES + 1)) }
        assertTrue(SetupData(ByteArray(SetupData.MAX_BYTES) { -1 }).encode().size < 120 * 1024)
    }

    @Test
    fun printing_a_message_shows_no_secret_title_link_or_cue() {
        val private = listOf("hidden", "フリーレン", "第1話", "こんにちは", "https://", "episode")
        everyKind.forEach { message -> private.forEach { assertFalse(it in message.toString(), "$it in ${message::class.simpleName}") } }
        // What a message holds can be printed by itself too
        listOf(offer.continueWatching.first(), offer, LinkPlayerState(showTitle = "フリーレン", currentCue = "こんにちは", posterUrl = "https://"))
            .forEach { part -> private.forEach { assertFalse(it in part.toString(), "$it in ${part::class.simpleName}") } }
    }

    @Test
    fun typed_text_is_cleaned() {
        assertEquals("student council x", cleanTyped("\nstudent\r\n\u0000\ncouncil\u2028x\u007f\r\n", isSingleLine = true))
        // A line break and the spaces beside it are one space
        assertEquals("student council x", cleanTyped(" \n student \n council\r\n \n  x \n", isSingleLine = true))
        assertEquals("  a  b ", cleanTyped("  a  b ", isSingleLine = true))
        assertEquals("a \n b", cleanTyped("a \n b", isSingleLine = false))
        assertEquals("a\nb\n\nc", cleanTyped("a\r\nb\t\r\u2028c", isSingleLine = false))
        assertEquals("日本語 👩‍👩‍👧", cleanTyped("日本語 👩‍👩‍👧", isSingleLine = true))
        assertEquals("x".repeat(MAX_TYPED), cleanTyped("x".repeat(MAX_TYPED + 1), isSingleLine = true))
        // Not half of an emoji
        assertEquals("x".repeat(MAX_TYPED - 1), cleanTyped("x".repeat(MAX_TYPED - 1) + "👧", isSingleLine = true))
    }
}
