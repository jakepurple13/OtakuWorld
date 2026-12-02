package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.updatecheck.failureMessage
import com.programmersbox.kmpuiviews.utils.toLocalDateTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ns_activity_checked
import otakuworld.kmpuiviews.generated.resources.ns_activity_next
import otakuworld.kmpuiviews.generated.resources.ns_activity_stopped
import otakuworld.kmpuiviews.generated.resources.uc_errors_title
import otakuworld.kmpuiviews.generated.resources.uc_no_report
import otakuworld.kmpuiviews.generated.resources.uc_summary_updates

@Composable
fun ActivityLog(
    entries: List<ActivityEntry>,
    dateFormat: DateTimeFormat<LocalDateTime>,
    onOpenErrors: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().animateContentSize().padding(vertical = 8.dp)) {
        entries.forEach { entry ->
            key(entry) {
                // Slides in the first time an entry shows up (e.g. after Check now finishes).
                val visible = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(
                    visibleState = visible,
                    enter = slideInVertically { -it / 2 } + fadeIn(),
                ) {
                    ActivityRow(entry, dateFormat, onOpenErrors)
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(
    entry: ActivityEntry,
    dateFormat: DateTimeFormat<LocalDateTime>,
    onOpenErrors: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val opensErrors = entry is ActivityEntry.SourceFailed || entry is ActivityEntry.Stopped
    val dot: Color
    val title: String
    val subtitle: String?
    val time: LocalDateTime?
    when (entry) {
        is ActivityEntry.Summary -> {
            dot = colors.primary
            title = pluralStringResource(Res.plurals.uc_summary_updates, entry.updated, entry.updated)
            subtitle = stringResource(Res.string.ns_activity_checked, entry.checked, entry.failed)
            time = entry.finishedAt.toLocalDateTime()
        }
        is ActivityEntry.SourceFailed -> {
            dot = colors.error
            title = entry.source
            subtitle = produceState("", entry) { value = failureMessage(entry.kind, entry.httpCode) }.value
            time = entry.finishedAt.toLocalDateTime()
        }
        is ActivityEntry.Stopped -> {
            dot = colors.error
            title = stringResource(Res.string.ns_activity_stopped)
            subtitle = stringResource(Res.string.uc_errors_title)
            time = entry.finishedAt.toLocalDateTime()
        }
        is ActivityEntry.NextCheck -> {
            dot = colors.outline
            title = stringResource(Res.string.ns_activity_next)
            subtitle = null
            time = entry.at
        }
        ActivityEntry.NoReport -> {
            dot = colors.outline
            title = stringResource(Res.string.uc_no_report)
            subtitle = null
            time = null
        }
    }

    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (opensErrors) Modifier.clickable(onClick = onOpenErrors) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .background(dot, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (opensErrors) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
        if (time != null) {
            Text(dateFormat.format(time), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}
