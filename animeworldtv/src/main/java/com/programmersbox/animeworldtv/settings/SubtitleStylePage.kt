package com.programmersbox.animeworldtv.settings

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.subtitles.SubtitleColor
import com.programmersbox.anime.shared.subtitles.SubtitleEdge
import com.programmersbox.anime.shared.subtitles.SubtitleFont
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.anime.shared.subtitles.apply
import com.programmersbox.anime.shared.subtitles.languageName
import com.programmersbox.anime.shared.subtitles.preferredLanguagesSummary
import com.programmersbox.anime.shared.subtitles.subtitleLanguages
import com.programmersbox.anime.shared.subtitles.toCaptionSpec
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.WideCardShape
import kotlinx.serialization.Serializable

/** The page behind "Subtitles" in Settings. */
@Serializable
data object SubtitleStyleKey : NavKey

private val PreviewWidth = 380.dp

/** Every option of the subtitles, with a line that shows them. The player has it over its episode too. */
@Composable
fun SubtitleStylePage(settings: SubtitleSettingsRepository) {
    val style = settings.stored { style }
    val save = rememberSave()
    var choosesLanguages by remember { mutableStateOf(false) }
    var asksReset by remember { mutableStateOf(false) }
    // From what is stored, because a key can come again before the page shows the last change
    fun change(transform: (SubtitleStyle) -> SubtitleStyle) = save { settings.update(transform) }

    val title = MaterialTheme.typography.headlineMedium
    val top = TvSizes.SafeY + with(LocalDensity.current) { title.lineHeight.toDp() } + 12.dp
    Box(Modifier.fillMaxSize()) {
        Text(
            "Subtitles",
            style = title,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
        )
        if (style != null) Preview(
            style = style,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = TvSizes.SafeY)
                .width(PreviewWidth)
                .fillMaxHeight(),
        )
        SettingsRows(
            rows = style?.let { rows(it, ::change, onLanguages = { choosesLanguages = true }, onReset = { asksReset = true }) }.orEmpty(),
            modifier = Modifier.padding(
                start = TvSizes.ContentStart - RowInset,
                top = top,
                end = TvSizes.SafeX + PreviewWidth + 24.dp - RowInset,
            ),
        )
        LanguagesPanel(
            visible = choosesLanguages,
            chosen = style?.preferredLanguages.orEmpty(),
            onChange = { transform -> change { it.copy(preferredLanguages = transform(it.preferredLanguages)) } },
            onDismiss = { choosesLanguages = false },
        )
        TvPanel(
            visible = asksReset,
            title = "Reset all subtitle options?",
            subtitle = "Your preferred languages too",
            items = listOf(
                TvPanelItem("keep", "Keep them") {},
                TvPanelItem("reset", "Reset") { save { settings.reset() } },
            ),
            onDismiss = { asksReset = false },
        )
    }
}

private fun rows(
    style: SubtitleStyle,
    change: ((SubtitleStyle) -> SubtitleStyle) -> Unit,
    onLanguages: () -> Unit,
    onReset: () -> Unit,
): List<SettingsRow> {
    fun step(up: Boolean, size: Int) = if (up) size else -size
    return listOf(
        StepRow("size", "Size", icon = Icons.Default.FormatSize, value = "${style.sizePercent}%") { up ->
            change { it.copy(sizePercent = it.sizePercent + step(up, 10)) }
        },
        ChoiceRow("font", "Font", null, Icons.Default.FontDownload, SubtitleFont.entries, style.font, { it.name }) { font ->
            change { it.copy(font = font) }
        },
        ChoiceRow("color", "Text color", null, Icons.Default.Palette, SubtitleColor.entries, style.textColor, { it.name }) { color ->
            change { it.copy(textColor = color) }
        },
        ChoiceRow("edge", "Edge", null, Icons.Default.BorderColor, SubtitleEdge.entries, style.edge, { it.name }) { edge ->
            change { it.copy(edge = edge) }
        },
        StepRow(
            key = "background",
            title = "Background",
            icon = Icons.Default.FormatColorFill,
            value = if (style.backgroundPercent == 0) "Off" else "${style.backgroundPercent}%",
        ) { up -> change { it.copy(backgroundPercent = it.backgroundPercent + step(up, 5)) } },
        StepRow("raise", "Raise from bottom", icon = Icons.Default.VerticalAlignBottom, value = "${style.raisePercent}%") { up ->
            change { it.copy(raisePercent = it.raisePercent + step(up, 1)) }
        },
        SwitchRow(
            key = "embedded",
            title = "Use styles from file",
            detail = "Some files bring their own fonts, colors and sizes",
            icon = Icons.Default.Style,
            on = style.useEmbeddedStyles,
        ) { on -> change { it.copy(useEmbeddedStyles = on) } },
        autoSubtitlesRow("Turn on by itself", style, change),
        subtitleLanguagesRow(style, onLanguages),
        SwitchRow(
            key = "signs",
            title = "Skip signs and songs",
            detail = "Rather chooses subtitles with all of the dialogue",
            icon = Icons.Default.MusicOff,
            on = style.skipSignsAndSongs,
        ) { on -> change { it.copy(skipSignsAndSongs = on) } },
        OpenRow("reset", "Reset", icon = Icons.Default.RestartAlt, onClick = onReset),
    )
}

internal fun autoSubtitlesRow(title: String, style: SubtitleStyle, change: ((SubtitleStyle) -> SubtitleStyle) -> Unit) = SwitchRow(
    key = "auto",
    title = title,
    detail = "Begins an episode with subtitles in a preferred language",
    icon = Icons.Default.AutoMode,
    on = style.autoEnable,
) { on -> change { it.copy(autoEnable = on) } }

/** @param onClick opens the [LanguagesPanel] */
internal fun subtitleLanguagesRow(style: SubtitleStyle, onClick: () -> Unit) = OpenRow(
    key = "languages",
    title = "Preferred languages",
    icon = Icons.Default.Language,
    value = preferredLanguagesSummary(style.preferredLanguages),
    onClick = onClick,
)

/** The rows never change places, or the one with focus would run away. */
@Composable
internal fun LanguagesPanel(
    visible: Boolean,
    chosen: List<String>,
    onChange: ((List<String>) -> List<String>) -> Unit,
    onDismiss: () -> Unit,
) = TvPanel(
    visible = visible,
    title = "Preferred languages",
    subtitle = "OK adds or removes one. Left and Right change its place.",
    // One from the phone may not be in the list
    items = (subtitleLanguages.map { it.first } + chosen).distinct().map { code ->
        val place = chosen.indexOf(code) + 1
        TvPanelItem(
            key = code,
            title = languageName(code),
            detail = if (place > 0) "${ordinal(place)} choice" else null,
            checked = place > 0,
            closes = false,
            onLeftRight = { direction -> onChange { it.moved(code, direction) } },
        ) { onChange { if (code in it) it - code else it + code } }
    },
    onDismiss = onDismiss,
)

private fun ordinal(place: Int) = when (place) {
    1 -> "1st"
    2 -> "2nd"
    3 -> "3rd"
    else -> "${place}th"
}

private fun List<String>.moved(code: String, by: Int): List<String> {
    val from = indexOf(code)
    val to = from + by
    return if (from < 0 || to !in indices) this else (this - code).toMutableList().apply { add(to, code) }
}

/** Drawn by the same view as in the player. It is almost as high as the screen, so the text is almost as big as there. */
@OptIn(UnstableApi::class)
@Composable
private fun Preview(style: SubtitleStyle, modifier: Modifier) = AndroidView(
    factory = { SubtitleView(it).apply { setCues(listOf(previewCue())) } },
    update = { it.apply(style.toCaptionSpec()) },
    modifier = modifier
        .semantics { contentDescription = "Preview" }
        .clip(WideCardShape)
        .drawBehind { drawScene() },
)

/** With a style of its own, as a line of a file can have it. The view leaves that out unless the user wants it. */
private fun previewCue(): Cue {
    val text = SpannableString("This is how subtitles look.")
    listOf(ForegroundColorSpan(0xFFFFC46B.toInt()), StyleSpan(Typeface.ITALIC)).forEach {
        text.setSpan(it, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return Cue.Builder().setText(text).build()
}

/** Snow in front of a night sky. Every line of the text is over both. */
private fun DrawScope.drawScene() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0E1230), Color(0xFF2A2350), Color(0xFF120F22))))
    drawCircle(Color(0xFFFFF3D6), radius = size.width * .09f, center = Offset(size.width * .74f, size.height * .2f))
    val snow = Path().apply {
        moveTo(0f, size.height * .3f)
        lineTo(size.width * .42f, size.height * .42f)
        lineTo(size.width * .56f, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(snow, Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE6F5))))
}
