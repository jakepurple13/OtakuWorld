package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import com.programmersbox.kmpuiviews.domain.AppUpdate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.releasenotes.ChangeTag
import com.programmersbox.kmpuiviews.presentation.releasenotes.ChangelogRow
import com.programmersbox.kmpuiviews.presentation.releasenotes.kindColors
import com.programmersbox.kmpuiviews.presentation.releasenotes.labelRes
import com.programmersbox.kmpuiviews.presentation.releasenotes.releaseDate
import kotlin.math.roundToInt
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.app_update_all_notes
import otakuworld.kmpuiviews.generated.resources.app_update_allow
import otakuworld.kmpuiviews.generated.resources.app_update_allow_to_finish
import otakuworld.kmpuiviews.generated.resources.app_update_allowed
import otakuworld.kmpuiviews.generated.resources.app_update_alerts
import otakuworld.kmpuiviews.generated.resources.app_update_alerts_off
import otakuworld.kmpuiviews.generated.resources.app_update_alerts_on
import otakuworld.kmpuiviews.generated.resources.app_update_before_installing
import otakuworld.kmpuiviews.generated.resources.app_update_cancel
import otakuworld.kmpuiviews.generated.resources.app_update_cancelled_note
import otakuworld.kmpuiviews.generated.resources.app_update_check_failed
import otakuworld.kmpuiviews.generated.resources.app_update_checked
import otakuworld.kmpuiviews.generated.resources.app_update_checking
import otakuworld.kmpuiviews.generated.resources.app_update_days_ago
import otakuworld.kmpuiviews.generated.resources.app_update_download
import otakuworld.kmpuiviews.generated.resources.app_update_download_failed
import otakuworld.kmpuiviews.generated.resources.app_update_download_no_size
import otakuworld.kmpuiviews.generated.resources.app_update_downloading
import otakuworld.kmpuiviews.generated.resources.app_update_hours_ago
import otakuworld.kmpuiviews.generated.resources.app_update_install_downloaded
import otakuworld.kmpuiviews.generated.resources.app_update_install_failed
import otakuworld.kmpuiviews.generated.resources.app_update_install_from
import otakuworld.kmpuiviews.generated.resources.app_update_install_needed_now
import otakuworld.kmpuiviews.generated.resources.app_update_install_needed_once
import otakuworld.kmpuiviews.generated.resources.app_update_installing
import otakuworld.kmpuiviews.generated.resources.app_update_just_now
import otakuworld.kmpuiviews.generated.resources.app_update_minutes_ago
import otakuworld.kmpuiviews.generated.resources.app_update_notes_missing
import otakuworld.kmpuiviews.generated.resources.app_update_open_github
import otakuworld.kmpuiviews.generated.resources.app_update_open_release
import otakuworld.kmpuiviews.generated.resources.app_update_releases_behind
import otakuworld.kmpuiviews.generated.resources.app_update_remind_later
import otakuworld.kmpuiviews.generated.resources.app_update_retry
import otakuworld.kmpuiviews.generated.resources.app_update_skip
import otakuworld.kmpuiviews.generated.resources.app_update_skipped
import otakuworld.kmpuiviews.generated.resources.app_update_storage
import otakuworld.kmpuiviews.generated.resources.app_update_storage_detail
import otakuworld.kmpuiviews.generated.resources.app_update_storage_free
import otakuworld.kmpuiviews.generated.resources.app_update_storage_low
import otakuworld.kmpuiviews.generated.resources.app_update_turn_on
import otakuworld.kmpuiviews.generated.resources.app_update_undo
import otakuworld.kmpuiviews.generated.resources.app_update_up_to_date
import otakuworld.kmpuiviews.generated.resources.app_update_waiting
import com.programmersbox.kmpuiviews.utils.InstallPermission

private fun Long.megabytes(): String {
    val tenths = (this / 1_048_576.0 * 10).roundToInt()
    return "${tenths / 10}.${tenths % 10} MB"
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun relativeChecked(millis: Long): String {
    val minutes = ((Clock.System.now().toEpochMilliseconds() - millis) / 60_000).coerceAtLeast(0).toInt()
    val ago = when {
        minutes < 1 -> stringResource(Res.string.app_update_just_now)
        minutes < 60 -> stringResource(Res.string.app_update_minutes_ago, minutes)
        minutes < 60 * 24 -> stringResource(Res.string.app_update_hours_ago, minutes / 60)
        else -> stringResource(Res.string.app_update_days_ago, minutes / (60 * 24))
    }
    return stringResource(Res.string.app_update_checked, ago)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateHero(state: AppUpdateUiState, onRetry: () -> Unit, modifier: Modifier = Modifier, showSize: Boolean = true) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            val offered = state.offeredVersion
            if (offered != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        AppUpdate.displayVersion(state.installedVersion),
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = TextDecoration.LineThrough,
                        color = strikeColor(),
                    )
                    Text("→", style = MaterialTheme.typography.titleMedium)
                    Text(offered, style = MaterialTheme.typography.displaySmall)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.releaseDate?.let { HeroChip(it.releaseDate()) }
                    if (showSize) state.sizeBytes?.let { HeroChip(it.megabytes()) }
                    if (state.notes.size > 1) HeroChip(stringResource(Res.string.app_update_releases_behind, state.notes.size))
                    state.lastCheckedMillis?.let { HeroChip(relativeChecked(it)) }
                }
            } else {
                AnimatedContent(state.phase, contentKey = { it::class }, transitionSpec = { fadeIn() togetherWith fadeOut() }) { phase ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when (phase) {
                            UpdatePhase.Checking -> Text(
                                stringResource(Res.string.app_update_checking),
                                style = MaterialTheme.typography.titleLarge
                            )

                            UpdatePhase.CheckFailed -> {
                                Text(
                                    stringResource(Res.string.app_update_check_failed),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                FilledTonalButton(onClick = onRetry) { Text(stringResource(Res.string.app_update_retry)) }
                            }

                            else -> {
                                Icon(Icons.Default.Verified, contentDescription = null)
                                Text(
                                    stringResource(Res.string.app_update_up_to_date),
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                        }
                        Text(AppUpdate.displayVersion(state.installedVersion), style = MaterialTheme.typography.bodyMedium)
                        state.lastCheckedMillis?.let { HeroChip(relativeChecked(it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun strikeColor() = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)

@Composable
private fun HeroChip(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
internal fun BeforeInstalling(
    state: AppUpdateUiState,
    installPermission: InstallPermission,
    alertsPermission: AlertsPermission,
    freeBytes: Long?,
    appName: String,
    reduced: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        SectionTitle(stringResource(Res.string.app_update_before_installing), Modifier.padding(bottom = 6.dp))
        val urgent = state.phase is UpdatePhase.PermissionRequired && !installPermission.granted
        ChecklistRow(
            icon = Icons.Default.InstallMobile,
            title = stringResource(Res.string.app_update_install_from, appName),
            detail = stringResource(
                if (urgent) Res.string.app_update_install_needed_now else Res.string.app_update_install_needed_once
            ),
            ok = installPermission.granted,
            actionLabel = stringResource(Res.string.app_update_allow),
            onAction = installPermission.request,
            highlight = urgent,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            modifier = Modifier.staggerIn(0, reduced),
        )
        ChecklistRow(
            icon = Icons.Default.Notifications,
            title = stringResource(Res.string.app_update_alerts),
            detail = stringResource(
                if (alertsPermission.granted) Res.string.app_update_alerts_on else Res.string.app_update_alerts_off,
                appName,
            ),
            ok = alertsPermission.granted,
            actionLabel = stringResource(Res.string.app_update_turn_on),
            onAction = alertsPermission.request,
            highlight = false,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.staggerIn(1, reduced),
        )
        val size = state.sizeBytes
        val low = size != null && freeBytes != null && freeBytes < size
        ChecklistRow(
            icon = Icons.Default.Storage,
            title = stringResource(Res.string.app_update_storage),
            detail = when {
                low -> stringResource(Res.string.app_update_storage_low, ((size ?: 0L) - (freeBytes ?: 0L)).megabytes())
                size != null && freeBytes != null ->
                    stringResource(Res.string.app_update_storage_detail, size.megabytes(), freeBytes.megabytes())

                size != null -> size.megabytes()
                freeBytes != null -> stringResource(Res.string.app_update_storage_free, freeBytes.megabytes())
                else -> ""
            },
            ok = !low,
            actionLabel = null,
            onAction = {},
            highlight = low,
            warning = low,
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            modifier = Modifier.staggerIn(2, reduced),
        )
    }
}

@Composable
private fun ChecklistRow(
    icon: ImageVector,
    title: String,
    detail: String,
    ok: Boolean,
    actionLabel: String?,
    onAction: () -> Unit,
    highlight: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    warning: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (highlight) colors.errorContainer else colors.surfaceContainer,
        contentColor = if (highlight) colors.onErrorContainer else colors.onSurface,
    ) {
        ListItem(
            leadingContent = { Icon(if (warning) Icons.Default.Warning else icon, contentDescription = null) },
            headlineContent = { Text(title) },
            supportingContent = if (detail.isNotEmpty()) ({ Text(detail) }) else null,
            trailingContent = {
                AnimatedContent(ok, transitionSpec = { fadeIn() togetherWith fadeOut() }) { allowed ->
                    when {
                        allowed && actionLabel != null -> Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = colors.primary)
                            Text(stringResource(Res.string.app_update_allowed), style = MaterialTheme.typography.labelMedium)
                        }

                        !allowed && actionLabel != null -> FilledTonalButton(onClick = onAction) { Text(actionLabel) }
                        allowed -> Icon(Icons.Default.CheckCircle, contentDescription = null, tint = colors.primary)
                        else -> Unit
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
internal fun NotesVersionCard(version: UpdateNotesVersion, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                listOfNotNull(version.name, version.date?.releaseDate()).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
            version.groups.forEach { (kind, entries) ->
                kind.labelRes()?.let {
                    val (container, content) = kindColors(kind)
                    ChangeTag(stringResource(it), container, content, Modifier.padding(start = 6.dp, top = 6.dp))
                }
                entries.forEach { ChangelogRow(text = it.body, kind = null, platform = it.platform) }
            }
        }
    }
}

@Composable
internal fun NotesMissing(modifier: Modifier = Modifier) {
    Text(
        stringResource(Res.string.app_update_notes_missing),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 4.dp)
    )
}

@Composable
internal fun UpdateFooter(onOpenGithub: (() -> Unit)?, onAllNotes: () -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        if (onOpenGithub != null) {
            FooterRow(
                stringResource(Res.string.app_update_open_github),
                onOpenGithub,
                RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
            )
        }
        FooterRow(
            stringResource(Res.string.app_update_all_notes),
            onAllNotes,
            if (onOpenGithub != null) {
                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            } else {
                RoundedCornerShape(20.dp)
            }
        )
    }
}

@Composable
private fun FooterRow(text: String, onClick: () -> Unit, shape: RoundedCornerShape) {
    Surface(onClick = onClick, shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        ListItem(
            headlineContent = { Text(text) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

/** The bottom dock: one primary action per [phase], with the secondary links under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateDock(
    state: AppUpdateUiState,
    phase: UpdatePhase,
    installPermission: InstallPermission,
    actions: AppUpdateActions,
    canInstall: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (phase) {
            UpdatePhase.Idle -> {
                Button(onClick = if (canInstall) actions.onDownload else actions.onOpenGithub, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (canInstall) {
                            state.sizeBytes?.let { stringResource(Res.string.app_update_download, it.megabytes()) }
                                ?: stringResource(Res.string.app_update_download_no_size)
                        } else {
                            stringResource(Res.string.app_update_open_release)
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = actions.onRemindLater) { Text(stringResource(Res.string.app_update_remind_later)) }
                    if (state.skipped) {
                        Text(stringResource(Res.string.app_update_skipped), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = actions.onUndoSkip) { Text(stringResource(Res.string.app_update_undo)) }
                    } else {
                        TextButton(onClick = actions.onSkip) {
                            Text(stringResource(Res.string.app_update_skip, state.offeredVersion.orEmpty()))
                        }
                    }
                }
            }

            is UpdatePhase.Downloading -> {
                val percent = (phase.fraction * 100).roundToInt()
                Text(stringResource(Res.string.app_update_downloading, percent), style = MaterialTheme.typography.titleSmall)
                LinearWavyProgressIndicator(progress = { phase.fraction }, modifier = Modifier.fillMaxWidth())
                state.sizeBytes?.let {
                    Text(
                        "${(it * phase.fraction).toLong().megabytes()} / ${it.megabytes()}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                TextButton(onClick = actions.onCancel) { Text(stringResource(Res.string.app_update_cancel)) }
            }

            is UpdatePhase.DownloadFailed -> FailureDock(
                stringResource(Res.string.app_update_download_failed, phase.message),
                actions.onDownload,
                actions.onOpenGithub,
            )

            is UpdatePhase.InstallFailed -> FailureDock(
                stringResource(Res.string.app_update_install_failed, phase.message),
                actions.onInstall,
                actions.onOpenGithub,
            )

            UpdatePhase.PermissionRequired -> Button(
                onClick = if (installPermission.granted) actions.onInstall else installPermission.request,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(Res.string.app_update_allow_to_finish)) }

            UpdatePhase.WaitingForConfirmation -> {
                Text(stringResource(Res.string.app_update_waiting), style = MaterialTheme.typography.titleSmall)
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }

            UpdatePhase.Installing -> {
                Text(stringResource(Res.string.app_update_installing), style = MaterialTheme.typography.titleSmall)
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }

            UpdatePhase.Cancelled -> {
                Button(onClick = actions.onInstall, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.app_update_install_downloaded))
                }
                Text(
                    stringResource(Res.string.app_update_cancelled_note),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            UpdatePhase.Checking, UpdatePhase.CheckFailed, UpdatePhase.UpToDate -> Unit
        }
    }
}

@Composable
private fun FailureDock(message: String, onRetry: () -> Unit, onOpenGithub: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onRetry) { Text(stringResource(Res.string.app_update_retry)) }
        OutlinedButton(onClick = onOpenGithub) { Text(stringResource(Res.string.app_update_open_github)) }
    }
}

/** Fades and slides a first-shown item in after an index-based delay; no-op with reduced motion. */
@Composable
internal fun Modifier.staggerIn(index: Int, reduced: Boolean): Modifier {
    if (reduced) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index * 40L).coerceAtMost(400L))
        progress.animateTo(1f, tween(260))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}
