package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.InstallPermission
import com.programmersbox.kmpuiviews.utils.rememberInstallPermission
import com.programmersbox.sharedcomponents.components.HideNavBarFromTransitionStart
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.app_update_check
import otakuworld.kmpuiviews.generated.resources.app_update_title
import otakuworld.kmpuiviews.generated.resources.app_update_whats_new
import otakuworld.kmpuiviews.generated.resources.goBack

data class AppUpdateActions(
    val onBack: () -> Unit,
    val onCheck: () -> Unit,
    val onDownload: () -> Unit,
    val onCancel: () -> Unit,
    val onInstall: () -> Unit,
    val onSkip: () -> Unit,
    val onUndoSkip: () -> Unit,
    val onRemindLater: () -> Unit,
    val onOpenGithub: () -> Unit,
    val onAllNotes: () -> Unit,
)

@Composable
fun AppUpdateScreen(viewModel: AppUpdateViewModel) {
    HideNavBarFromTransitionStart()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val installPermission = rememberInstallPermission()
    val alertsPermission = rememberAlertsPermission()
    val freeBytes = rememberFreeDownloadBytes()
    val nav = LocalNavActions.current
    val uriHandler = LocalUriHandler.current
    val buildInfo = koinInject<ReleaseNotesBuildInfo>()

    // Coming back from Android settings with installs allowed finishes the install on its own.
    val needsPermission = state.phase is UpdatePhase.PermissionRequired
    var autoInstallFired by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(needsPermission, installPermission.granted) {
        if (needsPermission && installPermission.granted && !autoInstallFired) {
            autoInstallFired = true
            viewModel.install()
        }
    }

    AppUpdateContent(
        state = state,
        installPermission = installPermission,
        alertsPermission = alertsPermission,
        freeBytes = freeBytes,
        appName = buildInfo.appName,
        actions = AppUpdateActions(
            onBack = nav::popBackStack,
            onCheck = viewModel::check,
            onDownload = viewModel::download,
            onCancel = viewModel::cancelDownload,
            onInstall = viewModel::install,
            onSkip = viewModel::skip,
            onUndoSkip = viewModel::undoSkip,
            onRemindLater = {
                viewModel.remindLater()
                nav.popBackStack()
            },
            onOpenGithub = {
                state.offeredVersion?.let { uriHandler.openUri(githubReleaseUrl(it)) }
            },
            onAllNotes = nav::releaseNotes,
        ),
    )
}

private fun LazyItemScope.motion(reduced: Boolean) =
    if (reduced) Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null) else Modifier.animateItem()

internal fun githubReleaseUrl(version: String) = "https://github.com/jakepurple13/OtakuWorld/releases/tag/v$version"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
internal fun AppUpdateContent(
    state: AppUpdateUiState,
    installPermission: InstallPermission,
    alertsPermission: AlertsPermission,
    freeBytes: Long?,
    actions: AppUpdateActions,
    appName: String = "",
    features: PlatformFeatures = platformFeatures,
) {
    val hasOffer = state.offeredVersion != null
    val reduced = rememberReducedMotion()
    var staggerDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(900)
        staggerDone = true
    }
    val stagger = reduced || staggerDone
    val layoutDirection = LocalLayoutDirection.current
    var dockHeightPx by remember { mutableIntStateOf(0) }
    val dockHeight = with(LocalDensity.current) { dockHeightPx.toDp() }
    val checking = state.isChecking || state.phase is UpdatePhase.Checking

    OtakuScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.app_update_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.goBack))
                    }
                },
                actions = {
                    IconButton(onClick = actions.onCheck, enabled = !checking) {
                        AnimatedContent(checking, transitionSpec = { fadeIn() togetherWith fadeOut() }) { busy ->
                            if (busy) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(4.dp))
                            } else {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = stringResource(Res.string.app_update_check),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(
                    start = padding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = padding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    // The measured dock already includes the bottom padding.
                    bottom = (if (hasOffer) dockHeight else padding.calculateBottomPadding()) + 24.dp,
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "hero") {
                    UpdateHero(state, actions.onCheck, motion(reduced), showSize = features.selfUpdate)
                }
                if (hasOffer) {
                    if (features.selfUpdate) {
                        item(key = "before") {
                            BeforeInstalling(
                                state = state,
                                installPermission = installPermission,
                                alertsPermission = alertsPermission,
                                freeBytes = freeBytes,
                                appName = appName,
                                reduced = stagger,
                                modifier = motion(reduced),
                            )
                        }
                    }
                    item(key = "whats-new-title") {
                        SectionTitle(stringResource(Res.string.app_update_whats_new), motion(reduced))
                    }
                    if (state.notesAvailable) {
                        itemsIndexed(state.notes, key = { _, it -> "notes-${it.name}" }) { index, version ->
                            NotesVersionCard(version, motion(reduced).staggerIn(index + 3, stagger))
                        }
                    } else {
                        item(key = "notes-missing") { NotesMissing(motion(reduced)) }
                    }
                    item(key = "footer") {
                        UpdateFooter(actions.onOpenGithub.takeIf { features.selfUpdate }, actions.onAllNotes, motion(reduced))
                    }
                } else {
                    item(key = "footer") {
                        UpdateFooter(null, actions.onAllNotes, motion(reduced))
                    }
                }
            }
            if (hasOffer) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to MaterialTheme.colorScheme.background,
                                1f to MaterialTheme.colorScheme.background,
                            )
                        )
                        .onSizeChanged { dockHeightPx = it.height }
                        .padding(
                            bottom = maxOf(
                                padding.calculateBottomPadding(),
                                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                            )
                        )
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
                ) {
                    ElevatedCard(
                        shape = RoundedCornerShape(28.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AnimatedContent(
                            targetState = state.phase,
                            contentKey = { it::class },
                            transitionSpec = {
                                if (reduced) return@AnimatedContent fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 4 }) togetherWith
                                        (fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 4 }) using
                                        SizeTransform(clip = false)
                            },
                            label = "dock",
                            modifier = Modifier.padding(16.dp),
                        ) { phase ->
                            UpdateDock(state, phase, installPermission, actions, canInstall = features.selfUpdate)
                        }
                    }
                }
            }
        }
    }
}
