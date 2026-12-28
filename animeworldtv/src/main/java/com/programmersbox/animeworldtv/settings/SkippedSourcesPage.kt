package com.programmersbox.animeworldtv.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpuiviews.presentation.settings.updatesources.UpdateSourcesViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

/** The page behind "Skipped sources" in Settings. */
@Serializable
data object SkippedSourcesKey : NavKey

private fun favorites(count: Int) = when (count) {
    0 -> "No favorites"
    1 -> "1 favorite"
    else -> "$count favorites"
}

/** Every extension, with a switch for whether the update checks ask it. Never the titles, which may be locked. */
@Composable
fun SkippedSourcesPage(viewModel: UpdateSourcesViewModel = koinViewModel()) {
    val rows by viewModel.rows.collectAsState()
    val save = rememberSave()
    if (rows?.isEmpty() == true) return GoBackMessage("No sources are installed")
    Column(Modifier.padding(top = TvSizes.SafeY)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
        ) {
            Text("Skipped sources", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Checks for new episodes leave out the sources that are off.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsRows(
            rows = rows.orEmpty().map { row ->
                SwitchRow(
                    key = row.packageName,
                    title = row.name,
                    detail = if (row.failedLastCheck) "${favorites(row.favorites)} · Failed in the last check" else favorites(row.favorites),
                    on = !row.skipped,
                ) { on -> save { viewModel.setSkipped(listOf(row.packageName), skipped = !on) } }
            },
            modifier = Modifier.padding(start = TvSizes.ContentStart - RowInset, end = TvSizes.SafeX - RowInset),
        )
    }
}
