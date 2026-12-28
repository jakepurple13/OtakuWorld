package com.programmersbox.animeworldtv.settings.sections

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.programmersbox.animeworldtv.R
import com.programmersbox.animeworldtv.screensaver.TvScreensaverKind
import com.programmersbox.animeworldtv.screensaver.tvScreensaver
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.PanelRow
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.StepRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvCustomColor
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.rememberLookChange
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvCustomColor
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import org.koin.compose.koinInject
import kotlin.math.roundToInt

internal object AppearanceSection : SectionContent {
    @Composable
    override fun state(): String? = tvThemeColor.stored { asFlow() }?.name

    @Composable
    override fun Content(modifier: Modifier) {
        val look = lookRows()
        val context = LocalContext.current
        val appName = stringResource(R.string.app_name)
        var hasNoPage by remember { mutableStateOf(false) }

        SettingsRows(
            if (look == null) emptyList() else listOfNotNull(
                ChoiceRow(
                    key = "theme",
                    title = "Theme",
                    icon = Icons.Default.Palette,
                    options = TvThemeColor.entries,
                    selected = look.theme,
                    label = { it.name },
                ) { look.onTheme(it) },
                look.customColor,
                look.amoled,
                look.coverColors,
                look.cardSize,
                ChoiceRow(
                    key = "screensaver",
                    title = "Screensaver",
                    detail = "With a clock. Never shows what is incognito or in a locked list.",
                    icon = Icons.Default.Bedtime,
                    options = TvScreensaverKind.entries,
                    selected = look.shared.tvScreensaver,
                    label = { it.label },
                    optionDetail = { it.detail },
                ) { look.change { copy(screensaverType = it.stored) } },
                OpenRow(
                    key = "setScreensaver",
                    title = "Set as this TV's screensaver",
                    detail = if (hasNoPage) {
                        "This app can't open that page here. In the TV's settings, look for “Screensaver” or “Ambient mode”, often below " +
                                "System or Display, and choose $appName. If it isn't there, this TV only allows its own."
                    } else {
                        "Opens the TV's settings. Choose $appName there. Some TVs only allow their own."
                    },
                    icon = Icons.Default.Tv,
                    announces = true,
                ) { hasNoPage = !context.openScreensaverSettings() },
            ) + look.colorVision,
            modifier,
        )
    }
}

/**
 * How the app looks, for Settings and for the setup. Each of them puts the rows in an order of its own.
 *
 * @param theme the stored one
 * @param onTheme shows a theme and stores it
 * @param customColor null unless it is the one that shows
 * @param colorVision its kind, and what belongs to that. Empty where the TV can't do it.
 * @param shared the phone's settings
 */
internal class LookRows(
    val theme: TvThemeColor,
    val onTheme: (TvThemeColor) -> Unit,
    val customColor: SettingsRow?,
    val amoled: SettingsRow,
    val coverColors: SettingsRow,
    val cardSize: SettingsRow,
    val colorVision: List<PanelRow>,
    val shared: Settings,
    val change: (Settings.() -> Settings) -> Unit,
)

/** Null until everything is read. */
@Composable
internal fun lookRows(): LookRows? {
    val preferences = koinInject<NewSettingsHandling>().preferences
    val appearance = koinInject<TvAppearance>()
    val changeLook = rememberLookChange()
    val save = rememberSave()
    val theme = tvThemeColor.stored { asFlow() }
    val custom = tvCustomColor.stored { asFlow() }
    val cardSize = tvCardSize.stored { asFlow() }
    val shared = preferences.stored { data }
    fun change(update: Settings.() -> Settings) = save { preferences.updateData { it.update() } }

    if (theme == null || custom == null || cardSize == null || shared == null) return null
    return LookRows(
        theme = theme,
        onTheme = { changeLook(appearance.look.copy(theme = it)) },
        customColor = ChoiceRow(
            key = "customColor",
            title = "Custom color",
            icon = Icons.Default.Palette,
            options = TvCustomColor.entries,
            selected = custom,
            label = { it.name },
        ) { changeLook(appearance.look.copy(custom = it)) }.takeIf { theme == TvThemeColor.Custom },
        amoled = SwitchRow(
            key = "amoled",
            title = "AMOLED black",
            detail = "Pages and the menu are really black",
            icon = Icons.Default.DarkMode,
            // Not what is stored, or a press during a slow write would ask for the same again
            on = appearance.look.amoled,
        ) { changeLook(appearance.look.copy(amoled = it)) },
        coverColors = SwitchRow(
            key = "coverColors",
            title = "Color details from cover",
            detail = "Otherwise the page of a title has the colors of the theme",
            icon = Icons.Default.Colorize,
            on = shared.usePalette,
        ) { change { copy(usePalette = it) } },
        cardSize = ChoiceRow(
            key = "cardSize",
            title = "Card size",
            icon = Icons.Default.ZoomIn,
            options = TvCardSize.entries,
            selected = cardSize,
            label = { it.name },
            optionDetail = { "${it.columns} covers in a row" },
        ) { save { tvCardSize.set(it) } },
        colorVision = if (colorVisionSupported()) colorVisionRows(shared, ::change) else emptyList(),
        shared = shared,
        change = ::change,
    )
}

/** False if the TV has no such page, or keeps it to itself. */
private fun Context.openScreensaverSettings(): Boolean = try {
    startActivity(Intent(android.provider.Settings.ACTION_DREAM_SETTINGS))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

private fun colorVisionRows(shared: Settings, change: (Settings.() -> Settings) -> Unit): List<PanelRow> = listOfNotNull(
    ChoiceRow(
        key = "colorVision",
        title = "Color vision correction",
        detail = "Changes the colors of the app, not of videos",
        icon = Icons.Default.AccessibilityNew,
        options = ColorBlindnessType.entries,
        selected = shared.colorBlindnessType,
        label = { if (it == ColorBlindnessType.None) "Off" else it.name },
        optionDetail = {
            when (it) {
                ColorBlindnessType.None -> null
                ColorBlindnessType.Protanopia -> "Red looks dark or brown"
                ColorBlindnessType.Deuteranopia -> "Green looks like red or brown"
                ColorBlindnessType.Tritanopia -> "Blue looks like green"
            }
        },
    ) { change { copy(colorBlindnessType = it) } },
) + if (shared.colorBlindnessType == ColorBlindnessType.None) emptyList() else listOf(
    ChoiceRow(
        key = "colorVisionMode",
        title = "Color vision mode",
        icon = Icons.Default.AccessibilityNew,
        options = ColorVisionMode.entries,
        selected = shared.colorVisionMode,
        label = { it.name },
        optionDetail = {
            when (it) {
                ColorVisionMode.Correct -> "Makes colors easier to tell apart"
                ColorVisionMode.Simulate -> "Shows colors as somebody with it sees them"
            }
        },
    ) { change { copy(colorVisionMode = it) } },
    StepRow(
        key = "colorVisionStrength",
        title = "Strength",
        icon = Icons.Default.AccessibilityNew,
        value = "${(shared.strength * 100).roundToInt()}%",
    ) { up -> change { copy(colorVisionStrength = ((strength * 10).roundToInt() + if (up) 1 else -1).coerceIn(0, 10) / 10f) } },
)

private val Settings.strength get() = colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT
