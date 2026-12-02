package com.programmersbox.kmpuiviews.presentation.components.blurkind

import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandlerObject
import dev.chrisbanes.haze.HazePerformanceMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

@Serializable
enum class BlurQuality { Performance, Balanced, Quality }

fun BlurQuality.toHazeMode(): HazePerformanceMode = when (this) {
    BlurQuality.Performance -> HazePerformanceMode.Performance
    BlurQuality.Balanced -> HazePerformanceMode.Balanced
    BlurQuality.Quality -> HazePerformanceMode.Quality
}

@Serializable
enum class FadeCurve { Linear, Ease }

@Serializable
data class HazeBlurOptionsInfo(
    val materialId: String = "M3",
    val blurRadius: Float = 20f,
    val tint: Float = 0f,
    val noise: Float = 0.15f,
    val opacity: Float = 1f,
    val fadeLength: Float = 1f,
    val fadeCurve: FadeCurve = FadeCurve.Ease,
    val quality: BlurQuality = BlurQuality.Performance,
) {
    fun withMaterial(id: String): HazeBlurOptionsInfo {
        val material = HazeMaterialCatalog.byId(id)
        return copy(
            materialId = material.id,
            blurRadius = material.blurRadius,
            tint = material.tint,
            noise = material.noise,
        )
    }

    val isEdited: Boolean
        get() {
            val material = HazeMaterialCatalog.byId(materialId)
            return abs(blurRadius - material.blurRadius) > TOLERANCE ||
                abs(tint - material.tint) > TOLERANCE ||
                abs(noise - material.noise) > TOLERANCE
        }
}

val hazeBlurOptions = DataStoreHandlerObject<String, HazeBlurOptionsInfo>(
    key = stringPreferencesKey("haze_blur_options"),
    defaultValue = HazeBlurOptionsInfo(),
    mapToKey = { Json.encodeToString(it) },
    mapToType = { runCatching { Json.decodeFromString<HazeBlurOptionsInfo>(it) }.getOrNull() }
)

/** Slider ranges. Values that are stored as fractions are fractions here too. */
object BlurRanges {
    val NATIVE_RADIUS = 4f..48f
    val NATIVE_FADE = 0f..1.5f
    val NATIVE_TINT = 0f..0.8f

    val HAZE_RADIUS = 0f..240f
    val HAZE_TINT = 0f..1f
    val HAZE_NOISE = 0f..0.5f
    val HAZE_OPACITY = 0.1f..1f
    val HAZE_FADE_LENGTH = 0.1f..1f

    val REFRACTION_STRENGTH = 0f..1f
    val REFRACTION_HEIGHT_FRACTION = 0f..1f
    val REFRACTION_DISPLACEMENT = 0f..50f
    val DEPTH = 0f..1f
    val GLASS_BLUR_RADIUS = 0f..100f
    val EDGE_SOFTNESS = 0f..50f
    val SPECULAR_INTENSITY = 0f..2f
    val AMBIENT_RESPONSE = 0f..1f
    val SPECULAR_EXPONENT = 1f..64f
    val FRESNEL_EXPONENT = 0.1f..10f
    val CHROMATIC_ABERRATION = 0f..1f
    val CHROMA_MULTIPLIER = 0f..2f

    val RIM_INTENSITY = 0f..1f
    val RIM_WIDTH = 0f..4f
    val RIM_SIDES = 0f..1f
    val OUTLINE_STRENGTH = 0f..1f
    val OUTLINE_WIDTH = 0f..3f
    val OUTLINE_TOP_BOTTOM = 0f..1f
}
