package com.programmersbox.anime.shared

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
    fun nothing_to_resume_without_episodes() = assertNull(resumeTarget(emptyList(), emptySet()) { 0 })
}
