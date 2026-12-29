package com.programmersbox.animeworldtv.onboarding

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.ItemsRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.titles.titleItems
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.TvPageOver
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.cardBorder
import com.programmersbox.animeworldtv.ui.focusScale
import com.programmersbox.animeworldtv.ui.remoteClickable
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private const val COVER = "cover"
private const val SAMPLE_TITLE = "Sample title"

/** What the remote can do that nothing on screen says. All of it is tried on samples. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object TipsStep : StepContent {
    override val title = "Three things to try"
    override val text = "Most of the app is behind these buttons. Try them here, or go on."
    override val icon = Icons.Default.SettingsRemote
    override val shape = MaterialShapes.Pill

    @Composable
    override fun Rows(modifier: Modifier) {
        val onboarding = koinInject<TvOnboarding>()
        val tried by onboarding.triedTips.collectAsState()
        val scope = rememberCoroutineScope()
        val cover = remember { FocusRequester() }
        var wasShort by remember { mutableStateOf(false) }
        var showsMenu by remember { mutableStateOf(false) }
        var showsPlayer by remember { mutableStateOf(false) }
        fun goToCover() {
            scope.launch {
                // A mouse can press the line before the rows ever had focus. They give it to the line first.
                repeat(2) { withFrameNanos { } }
                cover.requestFocus()
            }
        }

        fun line(tip: Tip, title: String, detail: String, icon: ImageVector, onClick: () -> Unit) =
            OpenRow(tip.name, title, detail, image = { TipIcon(icon, tip in tried) }, onClick = onClick)

        SettingsRows(
            listOf(
                ItemsRow(COVER, "Sample", start = COVER) { items ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        HoldableCover(
                            onClick = {
                                items.press(COVER)
                                wasShort = true
                            },
                            onHold = {
                                items.press(COVER)
                                wasShort = false
                                onboarding.onTried(Tip.Hold)
                                showsMenu = true
                            },
                            modifier = items.place(COVER).focusRequester(cover),
                        )
                        CoverText(wasShort)
                    }
                },
                line(Tip.Hold, "Hold OK on a title", "Opens its menu", Icons.Default.TouchApp, ::goToCover),
                line(Tip.Jump, "Left and Right in the player", "Jump 10 seconds", Icons.Default.Forward10) { showsPlayer = true },
                line(Tip.Episodes, "Down in the player", "Opens the episodes", Icons.AutoMirrored.Filled.PlaylistPlay) { showsPlayer = true },
            ),
            modifier,
        )
        TvPanel(
            visible = showsMenu,
            title = SAMPLE_TITLE,
            subtitle = "Only a sample. Nothing in this menu does anything.",
            items = titleItems(favorite = false, onResume = {}, onDetails = {}, onFavorite = {}, onAddToList = {}, onPhone = {}),
            onDismiss = { showsMenu = false },
        )
        TvPageOver(showsPlayer, title = "Sample player", onDismiss = { showsPlayer = false }) {
            SamplePlayer(onTried = onboarding::onTried, onLeave = { showsPlayer = false })
        }
    }
}

@Composable
private fun TipIcon(icon: ImageVector, isTried: Boolean) = Box(
    Modifier.semantics { stateDescription = if (isTried) "Tried" else "Not tried yet" }
) {
    Crossfade(if (isTried) Icons.Default.CheckCircle else icon, animationSpec = changeSpec()) {
        Icon(it, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HoldableCover(onClick: () -> Unit, onHold: () -> Unit, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val scale = focusScale(isFocused, 1.08f)
    Box(
        modifier
            .size(LocalCardSize.current.cover)
            .semantics {
                contentDescription = SAMPLE_TITLE
                // Only the name of it. What it does is below.
                onLongClick("Open the menu", action = null)
            }
            .remoteClickable(interactions, onClick, onHold)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .cardBorder(isFocused, CoverShape)
    ) { SampleCover(0, Modifier.fillMaxSize()) }
}

/** @param wasShort whether OK was pressed on the cover, but not held */
@Composable
private fun CoverText(wasShort: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text("This stands for any title", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    Text(
        if (wasShort) "That was a short press. Hold OK until the menu opens." else "Go to it and hold OK.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}
