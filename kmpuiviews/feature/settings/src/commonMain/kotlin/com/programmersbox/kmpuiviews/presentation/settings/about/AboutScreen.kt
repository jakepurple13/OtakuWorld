package com.programmersbox.kmpuiviews.presentation.settings.about

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.presentation.components.settings.settingsTitleKey
import com.programmersbox.kmpuiviews.presentation.Screen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CatchingPokemon
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.currentAppVersion
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.selfUpdateSupported
import kotlinx.coroutines.launch
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.domain.NavGraphSource
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.releasenotes.whatsNewTarget
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.icons.Discord
import com.programmersbox.kmpuiviews.utils.composables.icons.Github
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.app_update_check
import otakuworld.kmpuiviews.generated.resources.app_update_check_failed
import otakuworld.kmpuiviews.generated.resources.app_update_checking
import otakuworld.kmpuiviews.generated.resources.app_update_skipped
import otakuworld.kmpuiviews.generated.resources.app_update_up_to_date
import otakuworld.kmpuiviews.generated.resources.join_discord
import otakuworld.kmpuiviews.generated.resources.release_notes
import otakuworld.kmpuiviews.generated.resources.release_notes_summary
import otakuworld.kmpuiviews.generated.resources.support
import otakuworld.kmpuiviews.generated.resources.support_summary
import otakuworld.kmpuiviews.generated.resources.updateTo
import otakuworld.kmpuiviews.generated.resources.update_available
import otakuworld.kmpuiviews.generated.resources.view_libraries_used
import otakuworld.kmpuiviews.generated.resources.view_on_github
import otakuworld.kmpuiviews.generated.resources.whats_new

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(
    composeSettingsDsl: ComposeSettingsDsl = koinInject(),
    usedLibraryClick: () -> Unit,
    onViewAccountInfoClick: () -> Unit,
    features: PlatformFeatures = platformFeatures,
) {
    val navActions = LocalNavActions.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val appConfig: AppConfig = koinInject()
    val navGraphSource: NavGraphSource = koinInject()
    val appUpdateRepository: AppUpdateRepository = koinInject()
    val appUpdate by appUpdateRepository.offered.collectAsStateWithLifecycle()
    val skippedVersion by appUpdateRepository.skippedVersion.collectAsStateWithLifecycle("")
    val isChecking by appUpdateRepository.isChecking.collectAsStateWithLifecycle()
    val lastCheckFailed by appUpdateRepository.lastCheckFailed.collectAsStateWithLifecycle()
    val lastCheckedMillis by appUpdateRepository.lastCheckedMillis.collectAsStateWithLifecycle()
    // Desktop updates from its toolbar. Everyone else uses the Update screen, which links to the release where it can't install.
    val usesUpdateScreen = selfUpdateSupported() || !features.selfUpdate
    val installedVersion = remember { currentAppVersion() }

    val releaseNotesRepository: ReleaseNotesRepository = koinInject()
    val releaseNotes by releaseNotesRepository.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { releaseNotesRepository.loadSaved() }
    // CategoryGroupListItem caches its content lambda, so read state here: plain values change the lambda.
    val updateVersion = appUpdate?.updateRealVersion
    val showUpdateRow = AppUpdate.checkForUpdate(installedVersion, updateVersion.orEmpty())
    val skipped = updateVersion == skippedVersion
    val checkStatus = when {
        usesUpdateScreen -> null
        isChecking -> Res.string.app_update_checking
        lastCheckFailed -> Res.string.app_update_check_failed
        lastCheckedMillis != null && appUpdate == null -> Res.string.app_update_up_to_date
        else -> null
    }
    val openWhatsNew = {
        whatsNewTarget(releaseNotes.versions, appUpdate?.updateRealVersion)
            ?.let(navActions::releaseNotesDetail)
            ?: navActions.releaseNotes()
    }

    SettingsScaffold(
        title = "About",
        titleKey = settingsTitleKey(Screen.Settings.About, LocalWindowSizeClass.current.widthSizeClass),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CategoryGroupListItem {
            if (showUpdateRow) {
                segmentedListItem(
                    content = { Text(stringResource(Res.string.update_available)) },
                    supportingContent = {
                        Text(
                            if (skipped) stringResource(Res.string.app_update_skipped)
                            else stringResource(Res.string.updateTo, updateVersion.orEmpty())
                        )
                    },
                    leadingContent = {
                        Icon(Icons.Default.SystemUpdateAlt, null, tint = Color(0xFF00E676))
                    },
                    onClick = { if (usesUpdateScreen) navActions.appUpdate() else openWhatsNew() },
                    trailingContent = { TextButton(onClick = { openWhatsNew() }) { Text(stringResource(Res.string.whats_new)) } },
                )
            }

            segmentedListItem(
                content = { Text(stringResource(Res.string.app_update_check)) },
                // Desktop checks in place, so the row itself reports the result
                supportingContent = checkStatus?.let { res -> @Composable { Text(stringResource(res)) } },
                leadingContent = { Icon(Icons.Default.Refresh, null) },
                onClick = { if (usesUpdateScreen) navActions.appUpdate() else scope.launch { appUpdateRepository.check() } },
            )

            segmentedListItem(
                content = { Text(stringResource(Res.string.release_notes)) },
                supportingContent = { Text(stringResource(Res.string.release_notes_summary)) },
                leadingContent = { Icon(Icons.Default.NewReleases, null) },
                onClick = navActions::releaseNotes,
            )

            segmentedListItem(
                content = { Text("View Onboarding Again") },
                leadingContent = { Icon(Icons.Default.CatchingPokemon, null) },
                onClick = { navActions.toOnboarding() },
            )
            if (features.libraryCredits) {
                segmentedListItem(
                    content = { Text(stringResource(Res.string.view_libraries_used)) },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, null) },
                    onClick = usedLibraryClick,
                )
            }
        }

        CategoryGroupListItem {
            segmentedListItem(
                content = { Text(stringResource(Res.string.view_on_github)) },
                leadingContent = { Icon(Icons.Github, null) },
                onClick = { uriHandler.openUri("https://github.com/jakepurple13/OtakuWorld/releases/latest") },
            )
            segmentedListItem(
                content = { Text(stringResource(Res.string.join_discord)) },
                leadingContent = { Icon(Icons.Discord, null) },
                onClick = { uriHandler.openUri("https://discord.gg/MhhHMWqryg") },
            )
            segmentedListItem(
                content = { Text(stringResource(Res.string.support)) },
                supportingContent = { Text(stringResource(Res.string.support_summary)) },
                leadingContent = { Icon(Icons.Default.AttachMoney, null) },
                onClick = { uriHandler.openUri("https://ko-fi.com/V7V3D3JI") },
            )
        }

        CategoryGroupListItem {
            segmentedListItem(
                content = { Text("Diagnostics") },
                leadingContent = { Icon(Icons.Default.Engineering, null) },
                onClick = navActions::diagnostics,
            )
            // Builds with a navigation graph (local desktop runs) need Developer to reach the Navigation map.
            if (BuildKonfig.IS_PRERELEASE || appConfig.isDebug || navGraphSource.available) {
                segmentedListItem(
                    content = { Text("Developer") },
                    leadingContent = { Icon(Icons.Default.BugReport, null) },
                    onClick = navActions::developer,
                )
            }
        }

        CategoryGroupListItem {
            apply(composeSettingsDsl.aboutSettings)
        }
    }
}
