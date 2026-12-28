package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.tv.material3.ColorScheme
import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DataStoreHandlerObject
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How long the start may wait for the stored values. */
private const val PATIENCE_MILLIS = 3_000L

/** How long a new look may wait for its sweep. That needs the app to be drawn, which doesn't happen behind another app. */
private const val SWEEP_PATIENCE_MILLIS = 2_000L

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

/** What the user picks the colors with. [custom] only shows with [TvThemeColor.Custom]. */
data class TvLook(val theme: TvThemeColor, val custom: TvCustomColor, val amoled: Boolean)

/** What [TvTheme] needs, as it is stored. Outside of the activity, so that a new one doesn't wait for it again. */
@Stable
class TvAppearance(private val settings: NewSettingsHandling) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var isLookKnown by mutableStateOf(false)
    private var isRestKnown by mutableStateOf(false)

    /** False until the stored values are read. Whatever is drawn before could be in the wrong colors. */
    val isKnown get() = isLookKnown && isRestKnown

    /** The last one that was picked or stored. [colors] follow it, because making them takes a while. */
    var look by mutableStateOf(TvLook(TvThemeColor.Crimson, TvCustomColor.Orange, SettingsSerializer().defaultValue.amoledMode))
        private set
    var colors by mutableStateOf(TvColors)
        private set
    var cardSize by mutableStateOf(TvCardSize.Normal)
        private set
    val colorVision = TvColorVision()

    // All of this is only for the main thread
    private var storedLook = look

    /** What [colors] were made from. */
    private var shownLook = look

    /** Counts the calls of [change], so that each knows whether it is still the last one. */
    private var lastChange = 0
    private var running = 0
    private val writing = Mutex()
    private var following = followStoredLook()

    init {
        val newVision = settings.preferences.data.orDefault { SettingsSerializer().defaultValue }
            .map { Triple(it.colorBlindnessType, it.colorVisionMode, it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT) }
            .distinctUntilChanged()
        scope.launch {
            combine(tvCardSize.asFlow().orDefault { TvCardSize.Normal }, newVision, ::Pair).collect { (cardSize, vision) ->
                this@TvAppearance.cardSize = cardSize
                if (colorVisionSupported()) colorVision.update(vision.first, vision.second, vision.third)
                isRestKnown = true
            }
        }
    }

    private fun followStoredLook() = scope.launch {
        combine(
            tvThemeColor.asFlow().orDefault { storedLook.theme },
            tvCustomColor.asFlow().orDefault { storedLook.custom },
            settings.preferences.data.map { it.amoledMode }.orDefault { storedLook.amoled },
            ::TvLook,
        ).collect { stored ->
            storedLook = stored
            // Often what is on the screen already. New colors would draw the whole app again, in the middle of a sweep.
            if (stored != shownLook) show(stored, colorsOf(stored))
            look = stored
            isLookKnown = true
        }
    }

    private suspend fun colorsOf(look: TvLook) = withContext(Dispatchers.Default) { tvColors(look.theme, look.custom.color, look.amoled) }

    private fun show(look: TvLook, colors: ColorScheme) {
        shownLook = look
        this.colors = colors
    }

    /**
     * Shows [look] at once and stores it. A stored value that comes in later and is the same changes nothing. When it can't be
     * stored, this throws and what is stored shows again. A newer call wins over one that is still running. Call it on the main thread.
     *
     * @param from where the sweep begins, in root coordinates. Without it, or without [sweep], the colors change at once.
     * @param sweep gets [from], and what changes the colors. See [rememberLookChange].
     */
    suspend fun change(look: TvLook, from: Offset?, sweep: ((Offset, () -> Unit) -> Unit)?) {
        if (look == this.look) return
        val number = ++lastChange
        this.look = look
        // Until all of them are stored. What is read before that can be older than what is on the screen.
        following.cancel()
        running++
        try {
            val colors = colorsOf(look)
            if (number != lastChange) return
            val shown = CompletableDeferred<Unit>()
            val apply = {
                // A sweep can also begin after the limit, when something else may show already
                if (!shown.isCompleted && number == lastChange) show(look, colors)
                shown.complete(Unit)
                Unit
            }
            if (from != null && sweep != null) {
                sweep(from, apply)
                withTimeoutOrNull(SWEEP_PATIENCE_MILLIS) { shown.await() }
            }
            if (!shown.isCompleted) apply()
            writing.withLock { if (number == lastChange) store(look) }
        } finally {
            if (--running == 0) following = followStoredLook()
        }
    }

    /** Only what is new, so that nothing is overwritten that the phone's sync changes. One that fails doesn't stop the others. */
    private suspend fun store(look: TvLook) {
        val stored = storedLook
        val results = listOf(
            runCatching {
                if (look.theme != stored.theme) tvThemeColor.set(look.theme)
                storedLook = storedLook.copy(theme = look.theme)
            },
            runCatching {
                if (look.custom != stored.custom) tvCustomColor.set(look.custom)
                storedLook = storedLook.copy(custom = look.custom)
            },
            runCatching {
                if (look.amoled != stored.amoled) settings.preferences.updateData { it.copy(amoledMode = look.amoled) }
                storedLook = storedLook.copy(amoled = look.amoled)
            },
        )
        results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
    }
}

/** [default] stands in for a store that fails or takes too long, until it can be read. */
private fun <T> Flow<T>.orDefault(default: () -> T): Flow<T> = channelFlow {
    val waiting = launch {
        delay(PATIENCE_MILLIS)
        send(default())
    }
    readAgain(
        onError = {
            if (waiting.isActive) {
                waiting.cancelAndJoin()
                send(default())
            }
        }
    ).collect {
        waiting.cancelAndJoin()
        send(it)
    }
}
