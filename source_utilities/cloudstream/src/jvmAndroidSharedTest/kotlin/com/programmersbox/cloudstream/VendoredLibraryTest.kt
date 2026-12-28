package com.programmersbox.cloudstream

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.syncproviders.providers.AniListApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals

class VendoredLibraryTest {

    // Older plugins still call these constructors; compiling this call is the real assertion.
    @Suppress("DEPRECATION", "DEPRECATION_ERROR")
    @Test
    fun deprecatedConstructorsCallable() {
        val link = ExtractorLink(
            "s", "n", "https://x/a.mp4", "r", Qualities.P720.value, mapOf(), null, ExtractorLinkType.VIDEO, emptyList()
        )
        val oldLink = ExtractorLink("s", "n", "https://x/a.m3u8", "r", Qualities.P720.value, true)
        val typedLink = ExtractorLink("s", "n", "https://x/a.mp4", "r", Qualities.P720.value, ExtractorLinkType.VIDEO)
        val episode = Episode("data", "name", 1, 2)
        val subtitle = SubtitleFile("en", "https://x/s.vtt")

        assertEquals("https://x/a.mp4", link.url)
        assertEquals(ExtractorLinkType.M3U8, oldLink.type)
        assertEquals("https://x/a.mp4", typedLink.url)
        assertEquals(2, episode.episode)
        assertEquals("en", subtitle.lang)
    }

    @Test
    fun newExtractorLinkBuildsM3u8() = runTest {
        val link = newExtractorLink("s", "n", "https://x/a.m3u8", ExtractorLinkType.M3U8) {
            referer = "r"
        }

        assertEquals(ExtractorLinkType.M3U8, link.type)
        assertEquals("r", link.getAllHeaders()["referer"])
    }

    // Plugins compiled with Compose read this field when their own classes are loaded.
    @Test
    fun classesHaveTheStableFieldOfCompose() {
        val expected = mapOf(
            Plugin::class.java to 8,
            AniListApi.Title::class.java to 0,
            AniListApi.CoverImage::class.java to 0,
            AniListApi.LikePageInfo::class.java to 0,
            AniListApi.SeasonNextAiringEpisode::class.java to 0,
            AniListApi.RecommendationConnection::class.java to 8,
        )
        val actual = expected.keys.associateWith { type ->
            type.fields.find { it.name == "\$stable" && it.declaringClass == type }
                ?.takeIf { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                ?.getInt(null)
        }

        assertEquals<Map<out Class<*>, Int?>>(expected, actual)
    }

    @Test
    fun aniListClassesKeepTheirJson() {
        checkJson(AniListApi.Title("e", null), """{"english":"e","romaji":null}""")
        checkJson(AniListApi.CoverImage("m", "l", null), """{"medium":"m","large":"l","extraLarge":null}""")
        checkJson(
            AniListApi.LikePageInfo(1, 2, 3, 4, true),
            """{"total":1,"currentPage":2,"lastPage":3,"perPage":4,"hasNextPage":true}""",
        )
        checkJson(AniListApi.SeasonNextAiringEpisode(5, null), """{"episode":5,"timeUntilAiring":null}""")
        checkJson(
            AniListApi.RecommendationConnection(nodes = listOf(AniListApi.Recommendation(null))),
            """{"edges":[],"nodes":[{"mediaRecommendation":null}]}""",
        )
    }

    private inline fun <reified T : Any> checkJson(value: T, json: String) {
        val jackson = jacksonObjectMapper()
        val kotlinx = Json { encodeDefaults = true }

        assertEquals(json, jackson.writeValueAsString(value))
        assertEquals(value, jackson.readValue<T>(json))
        assertEquals(json, kotlinx.encodeToString(value))
        assertEquals(value, kotlinx.decodeFromString<T>(json))
    }
}
