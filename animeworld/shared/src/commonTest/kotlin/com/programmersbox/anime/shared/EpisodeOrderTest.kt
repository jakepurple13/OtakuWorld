package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.CHAPTER_GROUP
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EpisodeOrderTest {

    private object Source : KmpApiService {
        override val baseUrl = "https://source.example"
        override val serviceName = "source"
    }

    private fun eps(count: Int) = List(count) { KmpChapterModel("Episode ${it + 1}", "e$it", "", "", Source) }

    @Test
    fun oldest_episode_comes_first() {
        val info = KmpInfoModel("", "", "", "", eps(3).reversed(), emptyList(), emptyList(), Source)

        assertEquals(eps(3), info.episodesOldestFirst())
    }

    @Test
    fun ranges_cover_every_episode() {
        assertEquals(listOf(1..24, 25..48, 49..50), episodeRanges(50))
        assertEquals(listOf(1..24), episodeRanges(24))
        assertEquals(emptyList(), episodeRanges(0))
    }

    // The furthest episode that is watched or started decides
    @Test
    fun resumes_after_the_furthest_episode() {
        assertEquals(0, resumeTarget(eps(5), emptySet()) { 0 }!!.index)
        assertEquals(3, resumeTarget(eps(5), setOf("e0", "e2")) { 0 }!!.index)
        assertEquals(
            2 to 90_000L,
            resumeTarget(eps(5), setOf("e0")) { if (it == "e2") 90_000 else 0 }!!.let { it.index to it.positionMs },
        )
    }

    @Test
    fun starts_over_when_everything_is_watched() {
        assertEquals(0 to 0L, resumeTarget(eps(2), setOf("e0", "e1")) { 0 }!!.let { it.index to it.positionMs })
        // A watched episode keeps its position near the end
        assertEquals(0 to 0L, resumeTarget(eps(1), setOf("e0")) { 90_000 }!!.let { it.index to it.positionMs })
    }

    @Test
    fun the_episode_after_a_watched_one_starts_at_the_beginning() {
        val target = resumeTarget(eps(3), setOf("e0")) { if (it == "e0") 90_000 else 0 }!!

        assertEquals(ResumeTarget(1, eps(3)[1], 0), target)
    }

    @Test
    fun resumes_within_the_dubbed_or_the_subbed_episodes() {
        // The order that a CloudStream show has
        val eps = listOf("d0", "d1", "s0", "s1").map { url ->
            KmpChapterModel(url, url, "", "", Source).apply { extras[CHAPTER_GROUP] = if (url[0] == 'd') "Dubbed" else "Subbed" }
        }

        // The dubbed ones are done, so they start over
        assertEquals("d0", resumeTarget(eps, setOf("d0", "d1")) { 0 }!!.episode.url)
        assertEquals("s1", resumeTarget(eps, setOf("d0", "s0")) { 0 }!!.episode.url)
        assertEquals("s0", resumeTarget(eps, setOf("s1")) { 0 }!!.episode.url)
        assertEquals("d0", resumeTarget(eps, emptySet()) { 0 }!!.episode.url)
    }

    @Test
    fun nothing_to_resume_without_episodes() = assertNull(resumeTarget(emptyList(), emptySet()) { 0 })

    /** A show with [urls], oldest first. */
    private fun showOf(vararg urls: String) =
        KmpInfoModel("", "", "", "", urls.map { KmpChapterModel(it, it, "", "", Source) }.reversed(), emptyList(), emptyList(), Source)

    @Test
    fun the_neighbors_of_an_episode() {
        val show = showOf("e0", "e1", "e2", "e3", "e4")

        assertEquals("e3", show.nextEpisode("e2")?.url)
        assertEquals("e1", show.previousEpisode("e2")?.url)
        assertNull(show.nextEpisode("e4"))
        assertNull(show.previousEpisode("e0"))
        assertNull(show.nextEpisode("gone"))
        assertNull(show.previousEpisode("gone"))
    }

    @Test
    fun an_episode_that_is_listed_twice_is_not_its_own_neighbor() {
        val show = showOf("e0", "e1", "e1", "e2")

        assertEquals("e2", show.nextEpisode("e1")?.url)
        assertEquals("e0", show.previousEpisode("e1")?.url)
    }

    @Test
    fun the_dubbed_episodes_do_not_go_on_with_the_subbed_ones() {
        // The order that a CloudStream show has
        val show = showOf("dub1", "dub2", "sub1", "sub2")
        show.chapters.forEach { it.extras[CHAPTER_GROUP] = it.url.take(3) }

        assertEquals("dub2", show.nextEpisode("dub1")?.url)
        assertNull(show.nextEpisode("dub2"))
        assertNull(show.previousEpisode("sub1"))
        assertEquals("sub1", show.previousEpisode("sub2")?.url)
    }
}
