package com.programmersbox.anime.ios

import com.programmersbox.kmpuiviews.IosAppSetup
import com.programmersbox.kmpuiviews.OtakuIosApp
import com.programmersbox.kmpuiviews.utils.bindsPlatformGenericInfo
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

private val animeIosModule = module {
    singleOf(::GenericAnimeIos).bindsPlatformGenericInfo()
}

/** Starts AnimeWorld. Call it once, when the app launches, on the main thread. */
fun createAnimeApp(isDebug: Boolean): OtakuIosApp = OtakuIosApp(
    IosAppSetup(
        appName = "AnimeWorld",
        isDebug = isDebug,
        forLaterName = "For Later",
        logo = Res.drawable.app_icon,
        appModule = animeIosModule,
    )
)
