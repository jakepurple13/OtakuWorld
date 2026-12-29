package com.programmersbox.lnreader

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginCalls
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.DateFormat
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Date

/**
 * A screen can hold this for longer than one version of the plugin is installed, so it asks for everything that an
 * update or a setting can change.
 *
 * @param current the plugin as it is installed now, or was before it was uninstalled
 * @param userAgent sent with image requests, unless the plugin sets its own
 */
open class LnReaderApiService(
    private val current: () -> InstalledLnPlugin,
    private val calls: LnPluginCalls,
    private val cache: () -> LnChapterCache,
    private val userAgent: String,
) : KmpApiService {
    val plugin: InstalledLnPlugin get() = current()

    private val imageHeaders: Map<String, String>
        get() = plugin.info?.imageHeaders.orEmpty().filter(::isAllowedHeader).let { headers ->
            if (headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) headers else headers + ("User-Agent" to userAgent)
        }

    // Some plugins read their site from their settings, so the plugin knows better than the repo.
    override val baseUrl: String get() = plugin.let { it.info?.site?.takeIf(LnUrl::isWebAddress) ?: it.entry.site }
    override val serviceName: String = "lnreader:${plugin.entry.id}"
    override val canScroll: Boolean = true
    override val canDownload: Boolean = false
    override val language: String? get() = LnLanguages.codeFor(plugin.entry.lang)
    override val displayName: String get() = plugin.entry.name + language?.let { " ($it)" }.orEmpty()
    // Without a latest list, recent() already serves the popular one.
    override val secondList: SecondList get() = if (plugin.info?.hasLatest == true) SecondList.Popular else SecondList.SameAsRecent

    override suspend fun recent(page: Int): List<KmpItemModel> = plugin { calls.popularNovels(page, latest = true).map(::toItem) }

    override suspend fun allList(page: Int): List<KmpItemModel> = plugin { calls.popularNovels(page, latest = false).map(::toItem) }

    override suspend fun search(searchText: CharSequence, page: Int, list: List<KmpItemModel>): List<KmpItemModel> =
        plugin { calls.searchNovels(searchText.toString(), page).map(::toItem) }

    override suspend fun itemInfo(model: KmpItemModel): KmpInfoModel = plugin {
        val path = LnUrl.pathOf(model.url, baseUrl)
        val novel = calls.parseNovel(path)
        val chapters = LnChapterLoader(calls, cache()).load(path, novel, plugin.info?.hasParsePage == true)
        val url = novelUrl(model.url, path, novel)
        KmpInfoModel(
            title = novel.name.ifBlank { model.title }.ifBlank { path },
            description = novel.summary.orEmpty(),
            url = url,
            imageUrl = coverUrl(novel.cover).ifEmpty { coverUrl(model.imageUrl) },
            // Plugins list the oldest chapter first.
            chapters = chapters.map { toChapter(it, url) }.reversed(),
            genres = novel.genres.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            alternativeNames = emptyList(),
            source = this,
        ).apply {
            // The app sends every extra as a header with the cover's request, and one with other characters breaks it.
            mapOf("author" to novel.author, "artist" to novel.artist, "status" to novel.status).forEach { (key, value) ->
                if (value != null && value.all { it in ' '..'~' }) extras[key] = value
            }
            extras.putAll(imageHeaders)
        }
    }

    override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> = plugin {
        val html = calls.parseChapter(LnUrl.pathOf(chapterModel.url, baseUrl))
        listOf(KmpStorage(link = html.ifBlank { "" }, mimeType = "text/html").apply { headers.putAll(imageHeaders) })
    }

    /** The default gives an empty list on a failure, and the reader could not say what went wrong. */
    override fun getChapterInfoFlow(chapterModel: KmpChapterModel): Flow<List<KmpStorage>> =
        flow { emit(chapterInfo(chapterModel)) }.dispatchIo()

    override suspend fun sourceByUrl(url: String): KmpItemModel = plugin {
        val path = LnUrl.pathOf(url, baseUrl)
        val novel = calls.parseNovel(path)
        KmpItemModel(
            title = novel.name.ifBlank { path },
            description = novel.summary.orEmpty(),
            url = novelUrl(url, path, novel),
            imageUrl = coverUrl(novel.cover),
            source = this,
        ).apply { extras.putAll(imageHeaders) }
    }

    private fun toItem(novel: LnNovelItem) = KmpItemModel(
        title = novel.name.ifBlank { novel.path },
        description = "",
        url = LnUrl.build(baseUrl, novel.path, novel.url),
        imageUrl = coverUrl(novel.cover),
        source = this,
    ).apply { extras.putAll(imageHeaders) }

    private fun toChapter(chapter: LnChapter, novelUrl: String): KmpChapterModel {
        val time = chapter.releaseTime?.let(::parseTime)
        return KmpChapterModel(
            name = chapter.name.ifBlank { chapter.path },
            url = LnUrl.build(baseUrl, chapter.path, chapter.url),
            uploaded = time?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } ?: chapter.releaseTime.orEmpty(),
            sourceUrl = novelUrl,
            source = this,
        ).apply { uploadedTime = time }
    }

    /**
     * The app knows a novel by the [url] it was opened with, so that stays, even if the plugin now gives another path or
     * address. A link from elsewhere becomes the one that the lists have.
     */
    private fun novelUrl(url: String, path: String, novel: LnNovel): String =
        if (LnUrl.savedPath(url) != null) url else LnUrl.build(baseUrl, path, novel.url.takeIf { novel.path == path })

    private fun coverUrl(cover: String?): String {
        if (cover.isNullOrBlank()) return ""
        val url = baseUrl.toHttpUrlOrNull()?.resolve(cover) ?: cover.toHttpUrlOrNull()
        return url?.toString().orEmpty()
    }

    /** Callers only catch [Exception], so an [Error] is wrapped. */
    private suspend fun <T> plugin(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: VirtualMachineError) {
            throw e
        } catch (e: Error) {
            throw IllegalStateException("$displayName: $e", e)
        }
    }
}

class ConfigurableLnReaderApiService(
    current: () -> InstalledLnPlugin,
    calls: LnPluginCalls,
    cache: () -> LnChapterCache,
    userAgent: String,
) : LnReaderApiService(current, calls, cache, userAgent), KmpConfigurableApiService

/** Whether both clients can send it: the image loader of one platform uses Ktor, the other sends headers as OkHttp allows them. */
private fun isAllowedHeader(header: Map.Entry<String, String>): Boolean = try {
    HttpHeaders.checkHeaderName(header.key)
    HttpHeaders.checkHeaderValue(header.value)
    Headers.headersOf(header.key, header.value)
    header.key.isNotEmpty()
} catch (_: IllegalArgumentException) {
    false
}

/** Milliseconds for an ISO date or date-time, in the device's time zone when [text] has none. Null for all else. */
private fun parseTime(text: String): Long? {
    val zone = ZoneId.systemDefault()
    val parsers = listOf(
        { OffsetDateTime.parse(text).toInstant() },
        { LocalDateTime.parse(text).atZone(zone).toInstant() },
        { LocalDate.parse(text).atStartOfDay(zone).toInstant() },
    )
    return parsers.firstNotNullOfOrNull { parse ->
        try {
            parse().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }
}
