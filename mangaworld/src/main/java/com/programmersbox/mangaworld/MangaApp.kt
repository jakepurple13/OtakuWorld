package com.programmersbox.mangaworld

import androidx.core.content.FileProvider
import com.programmersbox.kmpuiviews.xr.xrModule
import com.programmersbox.manga.pagetranslate.di.trimPageCacheAtStart
import com.programmersbox.uiviews.OtakuApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.module.Module
import org.koin.dsl.module

class MangaApp : OtakuApp() {
    override val buildModules: Module = module { includes(appModule, xrModule) }

    override fun onCreate() {
        super.onCreate()
        // Keeps the translated-page cache under its cap, off the main thread.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { trimPageCacheAtStart(cacheDir.absolutePath) }
    }

    override fun createFirebaseIds(): FirebaseIds = FirebaseIds(
        documentId = "favoriteManga",
        chaptersId = "chaptersRead",
        collectionId = "mangaworld",
        itemId = "mangaUrl",
        readOrWatchedId = "chapterCount",
    )
}

class GenericFileProvider : FileProvider()