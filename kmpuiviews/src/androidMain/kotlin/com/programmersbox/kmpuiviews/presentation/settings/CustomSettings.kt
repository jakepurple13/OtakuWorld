package com.programmersbox.kmpuiviews.presentation.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsSystemDaydream
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.ScreensaverType
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.layout_screensaver
import otakuworld.kmpuiviews.generated.resources.layout_screensaver_cover_carousel
import otakuworld.kmpuiviews.generated.resources.layout_screensaver_dashboard
import otakuworld.kmpuiviews.generated.resources.layout_screensaver_history_feed
import otakuworld.kmpuiviews.generated.resources.layout_screensaver_list_rotation
import otakuworld.kmpuiviews.generated.resources.layout_screensaver_stats

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreensaverTypeSettings(handling: NewSettingsHandling) {
    var screensaverType by handling.rememberScreensaverType()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.layout_screensaver),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 32.dp, top = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ScreensaverType.entries, key = { it.name }) { type ->
                ScreensaverCard(
                    selected = type == screensaverType,
                    onClick = { screensaverType = type },
                    label = stringResource(
                        when (type) {
                            ScreensaverType.Dashboard -> Res.string.layout_screensaver_dashboard
                            ScreensaverType.CoverCarousel -> Res.string.layout_screensaver_cover_carousel
                            ScreensaverType.HistoryFeed -> Res.string.layout_screensaver_history_feed
                            ScreensaverType.StatsDashboard -> Res.string.layout_screensaver_stats
                            ScreensaverType.CustomListRotation -> Res.string.layout_screensaver_list_rotation
                        }
                    ),
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    val context = LocalContext.current

    CategoryGroupListItem {
        segmentedListItem(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
                }
            },
            leadingContent = { Icon(Icons.Default.SettingsSystemDaydream, null) },
            content = { Text("View Screensaver Settings") }
        )
    }
}

@Composable
private fun ScreensaverCard(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        motion.defaultEffectsSpec(),
    )
    val outline by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        motion.defaultEffectsSpec(),
    )
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(2.dp, outline),
        modifier = modifier.width(92.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(6.dp),
        ) {
            Box(
                Modifier
                    .height(50.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF111111)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
