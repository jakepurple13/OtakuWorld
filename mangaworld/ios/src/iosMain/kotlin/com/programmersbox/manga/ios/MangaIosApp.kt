package com.programmersbox.manga.ios

import com.programmersbox.datastore.IosPaths
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.kmpuiviews.IosAppSetup
import com.programmersbox.kmpuiviews.OtakuIosApp
import com.programmersbox.kmpuiviews.utils.bindsPlatformGenericInfo
import com.programmersbox.manga.shared.downloads.DownloadedMediaHandler
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import com.programmersbox.manga.shared.mangaSharedModule
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

private val mangaIosModule = module {
    singleOf(::GenericMangaIos).bindsPlatformGenericInfo()
    // Both do nothing on iOS yet, but the shared reader and Downloads screen take them.
    factoryOf(::DownloadedMediaHandler)
    singleOf(::MangaDownloadManager)
    single {
        MangaNewSettingsHandling(
            createProtobuf(
                serializer = MangaNewSettingsSerializer,
                fileName = "${IosPaths.applicationSupport()}/MangaSettings.preferences_pb"
            )
        )
    }

    includes(mangaSharedModule())
}

/** Starts MangaWorld. Call it once, when the app launches, on the main thread. */
fun createMangaApp(isDebug: Boolean): OtakuIosApp = OtakuIosApp(
    IosAppSetup(
        appName = "MangaWorld",
        isDebug = isDebug,
        forLaterName = "For Later",
        logo = Res.drawable.app_icon,
        appModule = mangaIosModule,
    )
)
