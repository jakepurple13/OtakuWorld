package com.programmersbox.novel.ios

import com.programmersbox.kmpuiviews.IosAppSetup
import com.programmersbox.kmpuiviews.OtakuIosApp
import com.programmersbox.kmpuiviews.utils.bindsPlatformGenericInfo
import com.programmersbox.novel.shared.novelSharedModule
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

private val novelIosModule = module {
    singleOf(::GenericNovelIos).bindsPlatformGenericInfo()

    includes(novelSharedModule())
}

/** Starts NovelWorld. Call it once, when the app launches, on the main thread. */
fun createNovelApp(isDebug: Boolean): OtakuIosApp = OtakuIosApp(
    IosAppSetup(
        appName = "NovelWorld",
        isDebug = isDebug,
        forLaterName = "For Later",
        logo = Res.drawable.app_icon,
        appModule = novelIosModule,
    )
)
