package com.programmersbox.kmpuiviews.presentation.settings.behavior

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.general.MarkReadOnDownloadSettings
import com.programmersbox.kmpuiviews.presentation.settings.general.ShareChapterSettings
import com.programmersbox.kmpuiviews.presentation.settings.general.ShowDownloadSettings
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurGroupHeader
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.chapter_list_header
import otakuworld.kmpuiviews.generated.resources.episode_list_header
import otakuworld.kmpuiviews.generated.resources.history_header
import otakuworld.kmpuiviews.generated.resources.player_header

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContentReadingScreen(
    composeSettingsDsl: ComposeSettingsDsl = koinInject(),
    features: PlatformFeatures = platformFeatures,
) {
    val dataStoreHandling: DataStoreHandling = koinInject()
    val handling: NewSettingsHandling = koinInject()
    val sourceType = koinInject<KmpGenericInfo>().sourceType
    val showDownload by handling.rememberShowDownload()
    // Novel has no downloads.
    val hasDownloads = features.downloads && (sourceType == "manga" || sourceType == "anime")
    val motion = MaterialTheme.motionScheme

    SettingsScaffold(
        title = "Content & Reading",
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BlurGroupHeader(
            stringResource(
                if (sourceType == "anime") Res.string.episode_list_header else Res.string.chapter_list_header
            )
        )
        ChapterSwipeSection(handling = handling, sourceType = sourceType)

        CategoryGroup {
            item { ShareChapterSettings(handling = handling) }
            if (hasDownloads) item { ShowDownloadSettings(handling = handling) }
        }

        if (hasDownloads) {
            AnimatedVisibility(
                visible = showDownload,
                enter = expandVertically(motion.defaultSpatialSpec(), Alignment.Top) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec(), Alignment.Top) + fadeOut(motion.defaultEffectsSpec()),
            ) {
                MarkReadOnDownloadSettings(handling = handling)
            }
        }

        if (composeSettingsDsl.hasPlayerSettings) {
            BlurGroupHeader(stringResource(Res.string.player_header))
            composeSettingsDsl.playerSettings()
        }

        BlurGroupHeader(stringResource(Res.string.history_header))
        HistoryLimitCard(dataStoreHandling = dataStoreHandling)

        composeSettingsDsl.generalSettings()
        composeSettingsDsl.contentReadingSettings()
    }
}
