package com.programmersbox.novel.shared.reader

import androidx.lifecycle.ViewModelStore
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.novel.shared.ChapterHolder
import com.programmersbox.novel.shared.translate.NovelTranslationFactory
import com.programmersbox.telemetry.Analytics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.koin.core.module.Module
import org.koin.dsl.module

/** A view model over chapters whose loads each test scripts with [onLoad]. The list is newest first, as in the app. */
internal class ReadViewModelFixture(chapterCount: Int = 3) {
    private val store = ViewModelStore()
    private val database: ItemDatabase = createTestItemDatabase()
    val aiText = FakeAiText()
    val analytics = FakeAnalytics()
    val dao = database.itemDao()
    var translationFactory: NovelTranslationFactory? = null

    var onLoad: (KmpChapterModel) -> Flow<List<KmpStorage>> = { flow { emit(emptyList()) } }

    private val source = object : KmpApiService {
        override val baseUrl = "https://site.example"
        override val serviceName = "Novels"
        override fun getChapterInfoFlow(chapterModel: KmpChapterModel) = onLoad(chapterModel)
    }

    val chapters = List(chapterCount) {
        val number = chapterCount - it
        KmpChapterModel(
            name = "Chapter $number",
            url = "https://site.example/novel/$number#lnr=novel%2F$number",
            uploaded = "",
            sourceUrl = "https://site.example/novel",
            source = source,
        )
    }

    fun viewModel(chapter: Int = 0, downloadedTo: String? = null): ReadViewModel = ReadViewModel(
        novelReader = ReadViewModel.NovelReader(
            novelTitle = "Novel",
            novelUrl = chapters[chapter].url,
            novelInfoUrl = "https://site.example/novel",
            downloaded = downloadedTo != null,
            filePath = downloadedTo,
        ),
        chapterHolder = ChapterHolder().also {
            it.chapterModel = chapters[chapter]
            it.chapters = chapters
        },
        favoritesRepository = favoritesRepository(),
        aiText = aiText,
        dataStoreHandling = createTestDataStoreHandling(),
        analytics = analytics,
        translationFactory = translationFactory,
    ).also(::keep)

    private fun favoritesRepository() = FavoritesRepository(
        dao = dao,
        systemAlerter = SystemAlerter(),
        authManager = FakeAuthManager(),
        sourceRepository = SourceRepository(),
        analytics = analytics,
    )

    /** What the app's own modules give the view model. */
    fun dependencies(): Module = module {
        single { favoritesRepository() }
        single<AiText> { aiText }
        single { createTestDataStoreHandling() }
        single<Analytics> { analytics }
        single { TelemetrySourceNamer(SourceRepository(), dao) }
    }

    /** [close] clears it. */
    fun keep(viewModel: ReadViewModel) = store.put("vm${store.keys().size}", viewModel)

    /** Closes the reader. */
    fun leave() {
        store.clearAndJoin()
    }

    fun close() {
        store.clearAndJoin()
        database.close()
    }
}

internal fun html(text: String, headers: Map<String, String> = emptyMap()) =
    KmpStorage(link = text, mimeType = "text/html").apply { this.headers.putAll(headers) }
