package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DataStoreHandlerObject
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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

/** What [TvTheme] needs, as it is stored. Outside of the activity, so that a new one doesn't wait for it again. */
@Stable
class TvAppearance(settings: NewSettingsHandling) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** False until the stored values are read. Whatever is drawn before could be in the wrong colors. */
    var isKnown by mutableStateOf(false)
        private set
    var colors by mutableStateOf(TvColors)
        private set
    var cardSize by mutableStateOf(TvCardSize.Normal)
        private set
    val colorVision = TvColorVision()

    init {
        val shared = settings.preferences.data.orDefault(SettingsSerializer().defaultValue)
        val newColors = combine(
            tvThemeColor.asFlow().orDefault(TvThemeColor.Crimson),
            tvCustomColor.asFlow().orDefault(TvCustomColor.Orange),
            shared.map { it.amoledMode },
            ::Triple,
        )
            .distinctUntilChanged()
            .map { (theme, custom, amoled) -> tvColors(theme, custom.color, amoled) }
            .flowOn(Dispatchers.Default)
        val newVision = shared
            .map { Triple(it.colorBlindnessType, it.colorVisionMode, it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT) }
            .distinctUntilChanged()
        scope.launch {
            combine(newColors, tvCardSize.asFlow().orDefault(TvCardSize.Normal), newVision, ::Triple)
                .collect { (colors, cardSize, vision) ->
                    this@TvAppearance.colors = colors
                    this@TvAppearance.cardSize = cardSize
                    if (colorVisionSupported()) colorVision.update(vision.first, vision.second, vision.third)
                    isKnown = true
                }
        }
    }
}

/** [default] stands in for a store that fails or takes too long, until it can be read. */
private fun <T> Flow<T>.orDefault(default: T): Flow<T> = channelFlow {
    val waiting = launch {
        delay(PATIENCE_MILLIS)
        send(default)
    }
    readAgain(
        onError = {
            if (waiting.isActive) {
                waiting.cancelAndJoin()
                send(default)
            }
        }
    ).collect {
        waiting.cancelAndJoin()
        send(it)
    }
}
