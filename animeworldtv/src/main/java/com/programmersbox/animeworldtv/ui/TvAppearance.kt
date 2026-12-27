package com.programmersbox.animeworldtv.ui

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DataStoreHandlerObject
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** How long the start may wait for the stored values. */
private const val PATIENCE_MILLIS = 3_000L

// These three are only for this TV, so backups leave them out: see DataStoreHandling.deviceOnlyKeys

val tvThemeColor = DataStoreHandlerObject(
    key = stringPreferencesKey(DataStoreHandling.TV_THEME_COLOR),
    defaultValue = TvThemeColor.Crimson,
    mapToType = { name -> TvThemeColor.entries.find { it.name == name } },
    mapToKey = { it.name },
)

val tvCustomColor = DataStoreHandlerObject(
    key = stringPreferencesKey(DataStoreHandling.TV_CUSTOM_COLOR),
    defaultValue = TvCustomColor.Orange,
    mapToType = { name -> TvCustomColor.entries.find { it.name == name } },
    mapToKey = { it.name },
)

val tvCardSize = DataStoreHandlerObject(
    key = stringPreferencesKey(DataStoreHandling.TV_CARD_SIZE),
    defaultValue = TvCardSize.Normal,
    mapToType = { name -> TvCardSize.entries.find { it.name == name } },
    mapToKey = { it.name },
)

/** What [TvTheme] needs, as it is stored. */
@Stable
class TvAppearance internal constructor(private val settings: NewSettingsHandling) {
    /** False until the stored values are read. Whatever is drawn before could be in the wrong colors. */
    var isKnown by mutableStateOf(false)
        private set
    var colors by mutableStateOf(TvColors)
        private set
    var cardSize by mutableStateOf(TvCardSize.Normal)
        private set
    val colorVision = TvColorVision()

    internal suspend fun follow() = coroutineScope {
        launch {
            delay(PATIENCE_MILLIS)
            isKnown = true
        }
        val shared = settings.preferences.data
        val newColors = combine(tvThemeColor.asFlow(), tvCustomColor.asFlow(), shared.map { it.amoledMode }, ::Triple)
            .distinctUntilChanged()
            .map { (theme, custom, amoled) -> tvColors(theme, custom.color, amoled) }
            .flowOn(Dispatchers.Default)
        val newVision = shared
            .map { Triple(it.colorBlindnessType, it.colorVisionMode, it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT) }
            .distinctUntilChanged()
        combine(newColors, tvCardSize.asFlow().distinctUntilChanged(), newVision, ::Triple)
            .catch { Log.w("TvAppearance", "Not read: ${it::class.simpleName}") }
            .collect { (colors, cardSize, vision) ->
                this@TvAppearance.colors = colors
                this@TvAppearance.cardSize = cardSize
                if (colorVisionSupported()) colorVision.update(vision.first, vision.second, vision.third)
                isKnown = true
            }
        isKnown = true
    }
}

@Composable
fun rememberTvAppearance(): TvAppearance {
    val settings = koinInject<NewSettingsHandling>()
    val appearance = remember(settings) { TvAppearance(settings) }
    LaunchedEffect(appearance) { appearance.follow() }
    return appearance
}
