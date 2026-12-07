package com.programmersbox.kmpuiviews.tabs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import io.kamel.image.KamelImage
import io.kamel.image.asyncPainterResource
import org.koin.compose.getKoin

/** How opaque a sleeping tab's icon draws in the strip. */
private const val SleepingTabAlpha = 0.6f

/** The plain icon shown when covers are off: a book for titles and chapters, a play icon for episodes. */
fun plainTabIcon(key: TabKey?, videoChapters: Boolean): ImageVector? = when (key) {
    is TabKey.Title -> Icons.AutoMirrored.Filled.MenuBook
    is TabKey.Chapter -> if (videoChapters) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.MenuBook
    else -> null
}

/** How tab icons draw: covers, or plain icons when "Show covers on tabs" is off. */
internal class TabIconStyle(val showCovers: Boolean, val videoChapters: Boolean, val keys: TabKeys)

@Composable
internal fun rememberTabIconStyle(keys: TabKeys): TabIconStyle {
    // Plain collectAsState: the title bar has no lifecycle owner of its own.
    val showCovers by remember { tabShowCoversPref.asFlow() }.collectAsState(true)
    val koin = getKoin()
    // Only AnimeWorld registers it, and its chapters are episodes.
    val videoChapters = remember(koin) { koin.getOrNull<MiniPlayerSupported>()?.supported == true }
    return remember(showCovers, videoChapters, keys) { TabIconStyle(showCovers, videoChapters, keys) }
}

/**
 * A tab's icon in the strip (the strip's `tabLeading`): a spinner while the page reloads, Home's house, a cover or a
 * plain icon. Dimmed while the tab sleeps. It publishes its bounds for the cover that flies into a background tab,
 * and stays hidden while that cover is on its way.
 */
@Composable
internal fun TabIcon(tab: TabState, label: TabLabel, style: TabIconStyle, motion: TabMotionState) {
    val sleepAlpha by animateFloatAsState(
        targetValue = if (tab.sleeping.value) SleepingTabAlpha else 1f,
        animationSpec = motion.fade(TabMotion.Switch),
    )
    val iconModifier = Modifier
        .size(16.dp)
        .onGloballyPositioned { motion.slotBounds[tab.id] = it.boundsInWindow() }
        .graphicsLayer { alpha = if (tab.id in motion.flying) 0f else sleepAlpha }
    DisposableEffect(tab.id) { onDispose { motion.slotBounds.remove(tab.id) } }
    val plain = if (style.showCovers) null else plainTabIcon(style.keys.keyOf(tab.current), style.videoChapters)
    when {
        // The page in this tab is reloading, as a browser shows it in place of the favicon.
        tab.refresh.refreshing -> Box(iconModifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
        }

        tab.pinned -> Icon(Icons.Default.Home, null, iconModifier)
        plain != null -> Icon(plain, null, iconModifier)
        style.showCovers && label.imageUrl != null -> KamelImage(
            resource = { asyncPainterResource(label.imageUrl) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onFailure = { label.icon?.let { Icon(it, null, Modifier.size(16.dp)) } },
            modifier = iconModifier.clip(RoundedCornerShape(3.dp)),
        )

        label.icon != null -> Icon(label.icon, null, iconModifier)
    }
}

/** The strip's `tabTrailing`: a speaker while the tab's video plays. */
@Composable
internal fun TabPlayingIndicator(tab: TabState) {
    if (tab.playing.value) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Playing", modifier = Modifier.size(14.dp))
    }
}
