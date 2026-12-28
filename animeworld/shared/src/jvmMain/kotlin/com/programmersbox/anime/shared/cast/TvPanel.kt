package com.programmersbox.anime.shared.cast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.programmersbox.anime.shared.videoplayer.upscaling.AnchoredPositionProvider

/** Shows [content], a [TvPanel], below the layout that this is in, for as long as it [isOpen] and fades out. */
@Composable
internal fun TvPanelPopup(isOpen: Boolean, onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = isOpen
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val positionProvider = remember { AnchoredPositionProvider(below = true) { origin = it } }

    if (visibleState.currentState || visibleState.targetState) {
        Popup(
            popupPositionProvider = positionProvider,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true, dismissOnClickOutside = true),
        ) {
            val spatial = MaterialTheme.motionScheme
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(spatial.defaultEffectsSpec()) +
                    scaleIn(spatial.defaultSpatialSpec(), initialScale = .95f, transformOrigin = origin) +
                    slideInVertically(spatial.defaultSpatialSpec()) { -it / 20 },
                exit = fadeOut(spatial.fastEffectsSpec()) + scaleOut(spatial.fastSpatialSpec(), targetScale = .95f, transformOrigin = origin),
            ) { content() }
        }
    }
}

/** The look of everything about the TV that opens. With [focus] it has the focus itself, so that a key presses no button. */
@Composable
internal fun TvPanel(
    focus: FocusRequester,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .width(330.dp)
            .onKeyEvent { event -> (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onDismiss() } }
            .focusRequester(focus)
            .focusable(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column(
            Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Anybody in the network can have written it, so it never takes more than its line. */
@Composable
internal fun NetworkText(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.clipToBounds())
