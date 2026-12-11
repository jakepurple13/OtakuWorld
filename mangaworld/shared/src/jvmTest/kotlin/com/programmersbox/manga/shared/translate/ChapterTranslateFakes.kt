package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterReadiness
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.readers.FromRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile

internal val chapterSource = FakeApiService()
internal val jaEn = ChapterPair(source = "ja", target = "en", style = LetterStyle())
internal val autoEn = ChapterPair(source = null, target = "en", style = LetterStyle())

internal fun chapter(n: Int) = KmpChapterModel("Chapter $n", "https://m/$n", "", "https://m", chapterSource)

/** A chapter from a source that states [language]. */
internal fun chapterIn(language: String, n: Int) =
    KmpChapterModel("Chapter $n", "https://m/$n", "", "https://m", object : KmpApiService by chapterSource {
        override val language: String = language
    })

internal fun modelFile(name: String) = ModelFile(name, 2_000_000, "sha", "Apache-2.0")

/** Rows are set by the test; enqueue and cancel are recorded. */
internal class FakeChapterQueue : ChapterTranslateQueue {
    val rows = MutableStateFlow<List<ChapterTranslateProgress>>(emptyList())
    val enqueued = mutableListOf<Pair<List<String>, ChapterPair>>()
    val cancelled = mutableListOf<String>()

    /** Ordered log a test can share with other fakes: "cancel:<url>". */
    val events = mutableListOf<String>()

    override fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair) {
        enqueued += chapters.map { it.url } to pair
    }

    override fun cancel(chapterUrl: String) {
        cancelled += chapterUrl
        events += "cancel:$chapterUrl"
    }

    override fun clearFinished() = Unit

    override fun observe(): Flow<List<ChapterTranslateProgress>> = rows
}

/** Setup facts the test sets; a model download runs until the test sends Done or Failed for it. */
internal class FakeChapterSetup(
    var pair: ChapterPair? = jaEn,
    var missing: List<ModelFile> = emptyList(),
    var engine: Boolean = true,
    var seen: Boolean = true,
    var stored: Map<String, String> = emptyMap(),
    var ask: Boolean = false,
    /** Missing models by source, else [missing]. */
    var missingBySource: Map<String?, List<ModelFile>> = emptyMap(),
    /** Sources no reader covers. */
    var noReader: Set<String?> = emptySet(),
    /** [noReader] sources are covered by a user reader whose files are gone. */
    var filesMissing: Boolean = false,
    var rows: List<FromRow> = listOf(FromRow("ja", null), FromRow("zh", null), FromRow("en", null)),
) : ChapterTranslateSetup {
    override var available = true
    var storedReads = 0

    /** Thrown by the next [download] instead of a result. */
    var downloadThrows: Exception? = null

    /** Thrown by [readiness] while set. */
    var missingThrows: Exception? = null
    val downloads = MutableSharedFlow<ModelDownload>(extraBufferCapacity = 16)

    /** The stated language each [defaultPair] call got. */
    val stated = mutableListOf<String?>()

    override suspend fun defaultPair(itemUrl: String, stated: String?): ChapterPair? {
        this.stated += stated
        return pair
    }
    override suspend fun readiness(source: String?): ChapterReadiness {
        missingThrows?.let { throw it }
        if (source in noReader) return ChapterReadiness.NoReader(source.orEmpty(), filesMissing)
        val files = missingBySource[source] ?: missing
        return if (files.isEmpty()) ChapterReadiness.Ready else ChapterReadiness.Missing(files)
    }

    override fun fromRows() = rows
    override suspend fun askEveryTime() = ask
    override suspend fun engineReady() = engine
    override suspend fun promptSeen() = seen
    override suspend fun markPromptSeen() {
        seen = true
    }

    override fun download(file: ModelFile): Flow<ModelDownload> =
        downloadThrows?.let { e -> flow { throw e } } ?: downloads.transformWhile {
            emit(it)
            it is ModelDownload.Progress
        }

    override fun storedTargets(chapters: List<KmpChapterModel>, mangaTitle: String): Map<String, String> {
        storedReads++
        return stored.filterKeys { url -> chapters.any { it.url == url } }
    }
}
