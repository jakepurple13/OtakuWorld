package com.programmersbox.novel.shared

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.settings.SliderSetting
import com.programmersbox.novel.shared.translate.NovelShow
import kotlin.math.roundToInt

/** Body text size in sp for the novel reader. */
val novelTextSize = DataStoreHandler(
    key = intPreferencesKey("novel_text_size"),
    defaultValue = 16,
)

/** How a translated chapter shows: a [NovelShow] name. */
val novelTranslationShow = DataStoreHandler(
    key = stringPreferencesKey("novel_translation_show"),
    defaultValue = NovelShow.Translation.name,
)

/** The [NovelShow] that [novelTranslationShow] holds as [name]. */
internal fun novelShowOf(name: String): NovelShow = NovelShow.entries.find { it.name == name } ?: NovelShow.Translation

/** Translate the next chapter while the open one is read. */
val novelTranslateNext = DataStoreHandler(
    key = booleanPreferencesKey("novel_translate_next"),
    defaultValue = true,
)

/** Reader text size range in sp, shared by onboarding and settings. */
internal val NovelTextSizeRange = 12..24

/** Settings row for [novelTextSize]; the setting is written once, when the drag ends. */
@Composable
internal fun NovelTextSizeSetting(textSize: DataStoreHandler<Int> = novelTextSize) {
    var saved by textSize.asState()
    var sliderValue by remember(saved) { mutableFloatStateOf(saved.coerceIn(NovelTextSizeRange).toFloat()) }
    SliderSetting(
        sliderValue = sliderValue,
        updateValue = { sliderValue = it.roundToInt().toFloat() },
        range = NovelTextSizeRange.first.toFloat()..NovelTextSizeRange.last.toFloat(),
        steps = NovelTextSizeRange.last - NovelTextSizeRange.first - 1,
        settingTitle = { Text("Text size") },
        settingIcon = { Icon(Icons.Default.FormatSize, null) },
        format = { "${it.roundToInt()}sp" },
        onValueChangedFinished = { saved = sliderValue.roundToInt() },
    )
}
