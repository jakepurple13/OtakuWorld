package com.programmersbox.anime.shared.videoplayer

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SubtitleOverlayRaiseTest {

    /** Bottom-aligned ASS dialogue, the format whose fixed line position broke the raise setting on Android. */
    private val ass = """
        [Script Info]
        ScriptType: v4.00+
        PlayResX: 1280
        PlayResY: 720

        [V4+ Styles]
        Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
        Style: Default,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
        Dialogue: 0,0:00:00.00,0:01:00.00,Default,,0,0,0,,Raise me
    """.trimIndent()

    private fun bottomOfCue(raisePercent: Int): Float {
        val dir = createTempDirectory("overlay-raise").toFile()
        try {
            val file = File(dir, "Ep.0.English.ass").apply { writeText(ass) }
            val cues = runBlocking {
                SubtitleCueLoader(OkHttpClient()).load(KmpSubtitle(file.toURI().toString(), "English"), referer = null)
            }
            var bottom = 0f
            runComposeUiTest {
                setContent {
                    SubtitleOverlay(
                        cues = cues,
                        positionMs = 1_000,
                        style = SubtitleStyle(raisePercent = raisePercent),
                        modifier = Modifier.size(width = 1000.dp, height = PLAYER_HEIGHT.dp),
                    )
                }
                // The Outline edge draws the text twice (stroke under fill) at the same bounds.
                bottom = onAllNodesWithText("Raise me")[0].getBoundsInRoot().bottom.value
            }
            return bottom
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun raisingMovesAssDialogueUpByTheRaiseFraction() {
        val low = bottomOfCue(raisePercent = 6)
        val high = bottomOfCue(raisePercent = 30)
        // 24% of the player height, within a pixel of rounding.
        assertEquals(0.24f * PLAYER_HEIGHT, low - high, absoluteTolerance = 1f)
    }

    private companion object {
        const val PLAYER_HEIGHT = 600
    }
}
