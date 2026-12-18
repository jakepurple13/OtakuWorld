package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.sharedcomponents.components.HideNavBarFromTransitionStart
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.releasenotes.ChangeTag
import com.programmersbox.kmpuiviews.presentation.releasenotes.ChangelogRow
import com.programmersbox.kmpuiviews.presentation.releasenotes.kindColors
import com.programmersbox.kmpuiviews.presentation.releasenotes.labelRes
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.whats_new_all_notes
import otakuworld.kmpuiviews.generated.resources.whats_new_got_it
import otakuworld.kmpuiviews.generated.resources.whats_new_notes_unavailable
import otakuworld.kmpuiviews.generated.resources.whats_new_youre_on
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun WhatsNewAfterUpdateScreen(viewModel: WhatsNewAfterUpdateViewModel) {
    HideNavBarFromTransitionStart()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val nav = LocalNavActions.current
    WhatsNewAfterUpdateContent(
        state = state,
        onDone = nav::popBackStack,
        onAllNotes = {
            nav.popBackStack()
            nav.releaseNotes()
        },
    )
}

@Composable
internal fun WhatsNewAfterUpdateContent(
    state: WhatsNewState,
    onDone: () -> Unit,
    onAllNotes: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (!reduced) Confetti(Modifier.fillMaxSize())
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                CelebrationIcon(reduced)
                Text(
                    stringResource(Res.string.whats_new_youre_on, AppUpdate.displayVersion(state.version)),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp, bottom = 12.dp)
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (state.groups.isEmpty()) {
                        item(key = "unavailable") {
                            Text(
                                stringResource(Res.string.whats_new_notes_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(16.dp)
                            )
                        }
                    }
                    state.groups.forEach { (kind, entries) ->
                        item(key = "tag-$kind") { KindTag(kind, Modifier.animateItem()) }
                        itemsIndexed(entries, key = { index, _ -> "$kind-$index" }) { _, entry: ChangelogEntry ->
                            ChangelogRow(
                                text = entry.body,
                                kind = null,
                                platform = entry.platform,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
                TextButton(onClick = onAllNotes) { Text(stringResource(Res.string.whats_new_all_notes)) }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.whats_new_got_it))
                }
            }
        }
    }
}

@Composable
private fun KindTag(kind: ChangeKind, modifier: Modifier = Modifier) {
    kind.labelRes()?.let {
        val (container, content) = kindColors(kind)
        ChangeTag(stringResource(it), container, content, modifier.padding(start = 6.dp, top = 8.dp))
    }
}

@Composable
private fun CelebrationIcon(reduced: Boolean) {
    val scale = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (!reduced) scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Celebration, contentDescription = null, modifier = Modifier.size(48.dp))
        }
    }
}

private class Piece(
    val angle: Float,
    val speed: Float,
    val color: Color,
    val size: Float,
    val spin: Float,
)

/** A one-shot 1600 ms burst from just above the icon. */
@Composable
private fun Confetti(modifier: Modifier = Modifier) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.error,
    )
    val pieces = remember(colors) {
        val random = Random(7)
        List(36) {
            Piece(
                angle = random.nextFloat() * 2f * 3.1415927f,
                speed = 0.35f + random.nextFloat() * 0.65f,
                color = colors[it % colors.size],
                size = 6f + random.nextFloat() * 6f,
                spin = random.nextFloat() * 360f,
            )
        }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(1600, easing = LinearEasing)) }
    Canvas(modifier) {
        val t = progress.value
        if (t >= 1f) return@Canvas
        val origin = Offset(size.width / 2f, size.height * 0.14f)
        val reach = size.minDimension * 0.9f
        pieces.forEach { piece ->
            val travel = piece.speed * reach * (1f - (1f - t) * (1f - t))
            val x = origin.x + cos(piece.angle) * travel
            // Gravity pulls the pieces down as the burst fades.
            val y = origin.y + sin(piece.angle) * travel + t * t * size.height * 0.25f
            val dp = piece.size * density
            val rotation = piece.spin * t * 3f
            rotate(rotation, Offset(x, y)) {
                drawRect(
                    color = piece.color.copy(alpha = 1f - t),
                    topLeft = Offset(x - dp / 2f, y - dp / 2f),
                    size = Size(dp, dp * 0.6f),
                )
            }
        }
    }
}
