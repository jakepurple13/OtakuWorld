package com.programmersbox.anime.shared.downloads

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** The expected texts are what the phone app wrote before it shared this code. */
class EpisodeDownloadRequestsTest {

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
    }

    private val episode = KmpChapterModel("Part 1?", "https://hoshi.example/lantern/1", "", "", Hoshi)
    private val show =
        KmpInfoModel("Lantern: Road", "", "https://hoshi.example/lantern", "", listOf(episode), emptyList(), emptyList(), Hoshi)
    private val storage = KmpStorage(
        link = "https://cdn.example/1.m3u8",
        source = "https://hoshi.example/embed",
        quality = "1080p",
        mimeType = "application/x-mpegURL",
        subtitles = listOf(KmpSubtitle("https://cdn.example/en.vtt", "English")),
    )

    private fun written(storage: KmpStorage) =
        Json.encodeToString(episodeDownloadRequest(storage, episode, show, "/Movies/AnimeWorld/"))

    private fun expected(headers: String, stream: String, url: String) =
        """{"url":"$url","headers":{"accept":"*/*",""" +
            """"sec-ch-ua":"\"Chromium\";v=\"91\", \" Not;A Brand\";v=\"99\"","sec-ch-ua-mobile":"?0",""" +
            """"sec-fetch-user":"?1","sec-fetch-mode":"navigate","sec-fetch-dest":"video"$headers},$stream,""" +
            """"title":"Lantern: Road - Part 1?","folder":"/Movies/AnimeWorld/",""" +
            """"sidecar":{"chapterUrl":"https://hoshi.example/lantern/1","chapterName":"Part 1?",""" +
            """"itemUrl":"https://hoshi.example/lantern","source":"hoshi"}}"""

    private val stream = """"mimeType":"application/x-mpegURL","qualityHint":"1080p",""" +
        """"subtitles":[{"url":"https://cdn.example/en.vtt","lang":"English"}]"""

    @Test
    fun the_source_of_the_stream_is_the_referer() = assertEquals(
        expected(""","referer":"https://hoshi.example/embed"""", stream, "https://cdn.example/1.m3u8"),
        written(storage),
    )

    @Test
    fun the_headers_of_the_stream_win() {
        storage.headers["referer"] = "https://player.example/"
        storage.headers["X-Key"] = "1"
        assertEquals(
            expected(""","referer":"https://player.example/","X-Key":"1"""", stream, "https://cdn.example/1.m3u8"),
            written(storage),
        )
    }

    @Test
    fun a_stream_that_says_nothing() = assertEquals(
        expected("", """"mimeType":null,"qualityHint":null,"subtitles":[]""", ""),
        written(KmpStorage()),
    )
}
