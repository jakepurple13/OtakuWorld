package com.programmersbox.anime.ios

import androidx.compose.runtime.Composable
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.onboarding.animeOnboardingConfig
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.sharedcomponents.notifier.InAppNotifier

/**
 * Lists shows and episodes. There is no player on iOS yet, so this adds no player pages, player settings,
 * Videos page or cast.
 */
class GenericAnimeIos(
    appConfig: AppConfig,
    private val notifier: InAppNotifier,
) : GenericSharedAnime(appConfig = appConfig), PlatformGenericInfo {

    override val apkString: AppUpdate.AppUpdates.() -> String? = { "" }

    override val updateUnit: UpdateUnit get() = UpdateUnit.Episodes

    override val opensChapters: Boolean get() = false

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) = sayPlaybackIsUnavailable()

    private fun sayPlaybackIsUnavailable() {
        notifier.info(title = "Playback isn't available on iOS yet", key = "playback-unavailable")
    }

    // Only a loaded episode gets here, and nothing loads one.
    override fun playOrCast(
        navController: NavigationActions,
        storage: KmpStorage,
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
        seedColor: Int?,
    ) = sayPlaybackIsUnavailable()

    // PlatformFeatures hides downloads on iOS, so nothing calls these three.
    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) = Unit

    override suspend fun enqueueResolved(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) = Unit

    override fun onNoDownloadSources(model: KmpChapterModel) = Unit

    override fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit = {
        onboardingConfig = animeOnboardingConfig
    }

    @Composable
    override fun ProfileIcon(): String = ""
}
