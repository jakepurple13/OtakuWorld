package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BestMatchTest {

    private fun item(title: String, source: String = "a", url: String = "$source/$title") =
        KmpItemModel(title = title, description = "", url = url, imageUrl = "", source = FakeApiService(source))

    /** One answer list per source, each source holding one title. */
    private fun answers(vararg titles: String) = titles.mapIndexed { index, title -> listOf(item(title, "s$index")) }

    private fun match(
        query: String,
        answers: List<List<KmpItemModel>>,
        favorites: Set<String> = emptySet(),
        hold: CardHold? = null,
    ) = bestMatch(normalizeTitle(query), answers.map { SourceOutcome.Found(it) }, favorites, hold)

    private fun BestMatch?.urls() = this?.copies?.map { it.url }

    @Test
    fun normalizeLowercasesAndCollapsesPunctuation() {
        assertEquals("re zero starting life", normalizeTitle("Re:Zero  - Starting Life!"))
    }

    @Test
    fun normalizeKeepsEveryScript() {
        assertEquals("呪術廻戦", normalizeTitle("呪術廻戦"))
        assertEquals("나 혼자만 레벨업", normalizeTitle("나 혼자만 레벨업"))
        assertEquals("สวัสดี", normalizeTitle("สวัสดี"))
    }

    @Test
    fun normalizeKeepsLettersOutsideTheBasicPlane() {
        assertEquals("𠮷野家", normalizeTitle("𠮷野家"))
        assertNotEquals(normalizeTitle("𠮷野家"), normalizeTitle("𠀋野家"))
    }

    @Test
    fun normalizeKeepsNumericSymbols() {
        assertNotEquals(normalizeTitle("Overlord"), normalizeTitle("Overlord Ⅱ"))
        assertNotEquals(normalizeTitle("Ranma"), normalizeTitle("Ranma ½"))
    }

    @Test
    fun normalizeLeavesNothingOfPunctuation() {
        assertEquals("", normalizeTitle("!!!"))
    }

    @Test
    fun equalTitleBeatsPrefixOnMoreSources() {
        val card = match("one piece", answers("One Piece Party", "One Piece Party", "One Piece Party", "One Piece"))
        assertEquals("One Piece", card?.title)
        assertEquals("one piece", card?.key)
    }

    @Test
    fun prefixOnOneSourceIsPicked() {
        assertEquals("Solo Leveling", match("solo", answers("Solo Leveling"))?.title)
    }

    @Test
    fun prefixBeatsWholeWordsOnMoreSources() {
        val card = match("hero", answers("My Hero", "My Hero", "Hero Tales"))
        assertEquals("Hero Tales", card?.title)
    }

    @Test
    fun wholeWordsNeedTwoSources() {
        assertEquals("My Hero Academia", match("hero academia", answers("My Hero Academia", "My Hero Academia"))?.title)
        assertNull(match("hero academia", answers("My Hero Academia")))
    }

    @Test
    fun partOfAWordIsNotACandidate() {
        assertNull(match("less", answers("Moonless", "Moonless")))
    }

    @Test
    fun equalRankGoesToMostSources() {
        val card = match("solo", answers("Solo Max", "Solo Leveling", "Solo Leveling"))
        assertEquals("Solo Leveling", card?.title)
    }

    @Test
    fun equalRankAndSourcesGoesToFirstToArrive() {
        assertEquals("Solo Max", match("solo", answers("Solo Max", "Solo Leveling"))?.title)
    }

    @Test
    fun titlesWithNothingLeftNeverMatch() {
        assertNull(match("!!!", answers("!!!", "!!!")))
        assertNull(match("one", answers("???", "???")))
        assertNull(match("???", answers("???")))
    }

    @Test
    fun sameTitleTwiceInOneSourceGivesOneCopy() {
        val card = match("one piece", listOf(listOf(item("One Piece", url = "first"), item("one piece!", url = "second"))))
        assertEquals(listOf("first"), card.urls())
    }

    @Test
    fun favoriteCopyIsFirst() {
        val card = match("one piece", answers("One Piece", "ONE PIECE"), favorites = setOf("s1/ONE PIECE"))
        assertEquals(listOf("s1/ONE PIECE", "s0/One Piece"), card.urls())
        assertEquals("ONE PIECE", card?.title)
    }

    @Test
    fun heldOrderStaysAndNewcomersGoToTheEnd() {
        val card = match(
            "one piece",
            answers("One Piece", "One Piece", "One Piece", "One Piece"),
            favorites = setOf("s3/One Piece", "s0/One Piece"),
            hold = CardHold("one piece", listOf("s1/One Piece", "s0/One Piece")),
        )
        assertEquals(listOf("s1/One Piece", "s0/One Piece", "s2/One Piece", "s3/One Piece"), card.urls())
    }

    @Test
    fun newcomerSharingAHeldUrlStillGoesToTheEnd() {
        val card = match(
            "one piece",
            listOf("a", "b", "c").mapIndexed { index, source ->
                listOf(item("One Piece", source, url = if (index == 1) "/other" else "/op"))
            },
            hold = CardHold("one piece", listOf("/op", "/other")),
        )
        assertEquals(listOf("a", "b", "c"), card?.copies?.map { it.source.serviceName })
    }

    @Test
    fun heldNoCardStaysNoCard() {
        assertNull(match("one piece", answers("One Piece"), hold = CardHold(null, emptyList())))
    }

    @Test
    fun heldKeyWithNoCopiesGivesNoCard() {
        assertNull(match("one piece", answers("One Piece"), hold = CardHold("one piece party", listOf("s0/One Piece Party"))))
    }

    @Test
    fun heldCardWinsOverABetterLateMatch() {
        val card = match(
            "one piece",
            answers("One Piece Party", "One Piece", "One Piece"),
            hold = CardHold("one piece party", listOf("s0/One Piece Party")),
        )
        assertEquals("One Piece Party", card?.title)
    }
}
