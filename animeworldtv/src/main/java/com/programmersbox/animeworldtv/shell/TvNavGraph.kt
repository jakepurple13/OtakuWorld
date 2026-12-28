package com.programmersbox.animeworldtv.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.about.AppUpdateScreen
import com.programmersbox.animeworldtv.about.ErrorsScreen
import com.programmersbox.animeworldtv.about.LicensesKey
import com.programmersbox.animeworldtv.about.LicensesScreen
import com.programmersbox.animeworldtv.about.ReleaseNotesDetailScreen
import com.programmersbox.animeworldtv.about.ReleaseNotesScreen
import com.programmersbox.animeworldtv.about.TasksScreen
import com.programmersbox.animeworldtv.account.AccountKey
import com.programmersbox.animeworldtv.account.AccountScreen
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.account.SignInKey
import com.programmersbox.animeworldtv.account.SignInScreen
import com.programmersbox.animeworldtv.account.StatisticsKey
import com.programmersbox.animeworldtv.account.StatisticsScreen
import com.programmersbox.animeworldtv.account.SyncAdvancedKey
import com.programmersbox.animeworldtv.account.SyncAdvancedScreen
import com.programmersbox.animeworldtv.account.SyncTablesKey
import com.programmersbox.animeworldtv.account.SyncTablesScreen
import com.programmersbox.animeworldtv.browse.BrowseScreen
import com.programmersbox.animeworldtv.data.BackupKey
import com.programmersbox.animeworldtv.data.BackupScreen
import com.programmersbox.animeworldtv.data.RestoreContentsKey
import com.programmersbox.animeworldtv.data.RestoreContentsScreen
import com.programmersbox.animeworldtv.data.RestoreKey
import com.programmersbox.animeworldtv.data.RestoreScreen
import com.programmersbox.animeworldtv.data.StorageKey
import com.programmersbox.animeworldtv.data.StorageScreen
import com.programmersbox.animeworldtv.details.DetailsScreen
import com.programmersbox.animeworldtv.downloads.DownloadsScreen
import com.programmersbox.animeworldtv.downloads.TvDownloads
import com.programmersbox.animeworldtv.extensions.ExtensionsScreen
import com.programmersbox.animeworldtv.extensions.ReposKey
import com.programmersbox.animeworldtv.extensions.ReposScreen
import com.programmersbox.animeworldtv.extensions.SourcePreferencesScreen
import com.programmersbox.animeworldtv.home.HomeScreen
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.LibraryScreen
import com.programmersbox.animeworldtv.library.ListScreen
import com.programmersbox.animeworldtv.link.LinkedPhonesKey
import com.programmersbox.animeworldtv.link.LinkedPhonesScreen
import com.programmersbox.animeworldtv.link.PairPhone
import com.programmersbox.animeworldtv.link.PairScreen
import com.programmersbox.animeworldtv.onboarding.OnboardingKey
import com.programmersbox.animeworldtv.onboarding.OnboardingScreen
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.animeworldtv.player.PlayerScreen
import com.programmersbox.animeworldtv.search.FindTitle
import com.programmersbox.animeworldtv.search.SearchScreen
import com.programmersbox.animeworldtv.settings.IncognitoPage
import com.programmersbox.animeworldtv.settings.PlayerStyleKey
import com.programmersbox.animeworldtv.settings.PlayerStyleScreen
import com.programmersbox.animeworldtv.settings.SettingsScreen
import com.programmersbox.animeworldtv.settings.SkippedSourcesKey
import com.programmersbox.animeworldtv.settings.SkippedSourcesPage
import com.programmersbox.animeworldtv.settings.SourceOrderKey
import com.programmersbox.animeworldtv.settings.SourceOrderPage
import com.programmersbox.animeworldtv.settings.SubtitleStyleKey
import com.programmersbox.animeworldtv.settings.SubtitleStylePage
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.SetupPairKey
import com.programmersbox.animeworldtv.setup.SetupScreen
import com.programmersbox.animeworldtv.setup.SetupStepsKey
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.setup.WelcomeScreen
import com.programmersbox.animeworldtv.setup.isFinished
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.updates.OverviewOptionsKey
import com.programmersbox.animeworldtv.updates.OverviewOptionsPage
import com.programmersbox.animeworldtv.updates.OverviewScreen
import com.programmersbox.animeworldtv.updates.UpdateErrorsScreen
import com.programmersbox.animeworldtv.updates.UpdatesScreen
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.RecordTimeSpentDoing
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

/** A second press on the last button of the setup, which Home has replaced by then. */
private const val IGNORE_OK_MILLIS = 500L

/** The TV's own screens, in place of the phone's `buildKmpGraph()`. */
@OptIn(KoinExperimentalAPI::class)
fun tvNavGraph(): Module = module {
    navigation<TvHome> {
        val onboarding = koinInject<TvOnboarding>()
        val isAfterSetup = remember { onboarding.hasLedHome() }
        Box(if (isAfterSetup) Modifier.ignoreHeldOk(Unit, IGNORE_OK_MILLIS) else Modifier) { HomeScreen() }
    }
    navigation<Screen.GlobalSearchScreen> { SearchScreen(koinViewModel { parametersOf(it) }) }
    navigation<FindTitle> { SearchScreen(koinViewModel { parametersOf(Screen.GlobalSearchScreen(it.title)) }) }
    navigation<Screen.RecentScreen> { BrowseScreen() }
    navigation<Screen.FavoriteScreen> { LibraryScreen() }
    navigation<Screen.CustomListScreen.CustomListItem> { ListScreen(it.uuid, koinViewModel { parametersOf(it) }) }
    navigation<Screen.NotificationScreen> { UpdatesScreen() }
    navigation<TvDownloads> { DownloadsScreen() }
    navigation<Screen.UpdateCheckErrors> { UpdateErrorsScreen() }
    navigation<Screen.DailyOverview>(metadata = FullScreenMetadata) { OverviewScreen() }
    navigation<Screen.Settings> { SettingsScreen() }
    navigation<PlayerStyleKey> { PlayerStyleScreen() }
    navigation<SubtitleStyleKey> { SubtitleStylePage(koinInject()) }
    navigation<Screen.ExtensionListScreen> { ExtensionsScreen() }
    navigation<ReposKey> { ReposScreen() }
    navigation<SourceOrderKey> { SourceOrderPage(koinInject(), koinInject()) }
    navigation<SkippedSourcesKey> { SkippedSourcesPage() }
    navigation<Screen.IncognitoScreen> { IncognitoPage(koinInject(), koinInject(), koinInject(), koinInject(), koinInject()) }
    navigation<OverviewOptionsKey> { OverviewOptionsPage() }
    navigation<Screen.SourcePreferences> { SourcePreferencesScreen(it.serviceName) }
    navigation<LinkedPhonesKey> { LinkedPhonesScreen() }
    navigation<PairPhone> {
        val navActions = LocalNavActions.current
        // Not back: the user can be on another page by then
        val close = { navActions.remove(PairPhone) }
        PairScreen(onUseRemote = close, onLinked = close)
    }
    navigation<AccountKey> { AccountScreen() }
    navigation<SignInKey> { SignInScreen() }
    navigation<SyncTablesKey> { SyncTablesScreen(koinViewModel(), koinInject<AccountWork>()::syncChanges) }
    navigation<SyncAdvancedKey> { SyncAdvancedScreen() }
    navigation<StatisticsKey> { StatisticsScreen() }
    navigation<BackupKey> { BackupScreen() }
    navigation<RestoreKey> { RestoreScreen(isSetup = it.isSetup) }
    navigation<RestoreContentsKey> { RestoreContentsScreen(it.path, isSetup = it.isSetup) }
    navigation<StorageKey> { StorageScreen() }
    navigation<Screen.AppUpdate> { AppUpdateScreen() }
    navigation<Screen.ReleaseNotesScreen> { ReleaseNotesScreen() }
    navigation<Screen.ReleaseNotesDetail> { ReleaseNotesDetailScreen(it.version) }
    navigation<Screen.WorkerInfoScreen> { TasksScreen() }
    navigation<Screen.ExceptionScreen> { ErrorsScreen() }
    navigation<LicensesKey> { LicensesScreen() }
    navigation<WelcomeKey>(metadata = FullScreenMetadata) {
        val pages = koinInject<SetupPages>()
        val setup by pages.shown.collectAsState()
        val isUnderWay = setup?.isFinished == false
        WelcomeScreen(
            isUnderWay = isUnderWay,
            onPhone = { if (isUnderWay) pages.openSteps() else pages.showCode() },
            onRemote = pages::useRemote,
        )
    }
    navigation<SetupPairKey>(metadata = FullScreenMetadata) {
        val pages = koinInject<SetupPages>()
        PairScreen(onUseRemote = pages::useRemote, onLinked = pages::onLinked, forSetup = true)
    }
    navigation<SetupStepsKey>(metadata = FullScreenMetadata) { SetupScreen() }
    navigation<OnboardingKey>(metadata = FullScreenMetadata) { OnboardingScreen() }
    navigation<Screen.DetailsScreen.Details>(metadata = FullScreenMetadata) {
        DetailsScreen(koinViewModel { parametersOf(it) })
    }
    navigation<VideoScreen>(metadata = FullScreenMetadata) {
        // As in the phone's player
        RecordTimeSpentDoing()
        val anime = koinInject<GenericAnimeTv>()
        val navActions = LocalNavActions.current
        PlayerScreen(
            videoScreen = it,
            viewModel = koinViewModel { parametersOf(it) },
            episodeLoader = anime.episodeLoader,
            loadEpisode = { episode, show, fromSameServer ->
                if (fromSameServer) {
                    anime.playFromSameServer(episode, show, navActions)
                } else {
                    anime.chapterOnClick(episode, show.chapters, show, navActions)
                }
            },
        )
    }
}

/** Shown instead of crashing for a page without an entry in [tvNavGraph]. */
internal fun missingPageEntry(key: NavKey): NavEntry<NavKey> = NavEntry(key) {
    GoBackMessage("This page isn't on TV yet")
}

/** A page with nothing but [title] and a way back. */
@Composable
internal fun GoBackMessage(title: String) {
    val navActions = LocalNavActions.current
    val memory = rememberTvFocusMemory()
    TvPageMessage(title, text = null) {
        TvButton("Go back", onClick = { navActions.popBackStack() }, modifier = Modifier.focusMemory(memory, "back"))
    }
    RestoreFocus(memory, listOf("back"), "back")
}
