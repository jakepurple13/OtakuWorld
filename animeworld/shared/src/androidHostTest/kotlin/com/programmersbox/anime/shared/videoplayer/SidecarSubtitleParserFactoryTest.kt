package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.webvtt.WebvttParser
import com.programmersbox.kmpmodels.KmpSubtitle
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SidecarSubtitleParserFactoryTest {

    private val factory = SidecarSubtitleParserFactory()

    private fun format(mime: String) = Format.Builder().setSampleMimeType(mime).build()

    private fun cues(file: ByteArray, mime: String = UNKNOWN_SUBTITLE_MIME): List<Triple<Long, Long, String>> {
        val cues = mutableListOf<CuesWithTiming>()
        // An offset, as the parser may be given a slice of a bigger buffer.
        factory.create(format(mime)).parse(ByteArray(3) + file, 3, file.size, SubtitleParser.OutputOptions.allCues()) { cues += it }
        return cues.filter { it.cues.isNotEmpty() }
            .map { Triple(it.startTimeUs, it.durationUs, it.cues.single().text.toString()) }
    }

    private val hello = listOf(Triple(1_000_000L, 1_500_000L, "Hello"))

    @Test
    fun extensionlessFilesGiveCues() {
        for (file in listOf(VTT, SRT, ASS)) {
            for (prefix in listOf("", "\uFEFF", "\n\r\n", "\uFEFF\n\n")) {
                assertEquals(hello, cues((prefix + file).toByteArray()), prefix + file)
            }
        }
    }

    @Test
    fun utf16FilesGiveCues() {
        // UTF_16 writes a byte order mark.
        for (file in listOf(SRT, ASS)) assertEquals(hello, cues(file.toByteArray(Charsets.UTF_16)), file)
    }

    @Test
    fun unreadableFileGivesNoCues() {
        assertEquals(emptyList(), cues("<html>Not found</html>".toByteArray()))
        assertEquals(emptyList(), cues(ByteArray(0)))
    }

    @Test
    fun knownFormatsKeepTheirOwnParser() {
        assertIs<WebvttParser>(factory.create(format(MimeTypes.TEXT_VTT)))
        assertFailsWith<IllegalArgumentException> { cues(ASS.toByteArray(), MimeTypes.TEXT_VTT) }
        assertFalse(factory.supportsFormat(format(MimeTypes.APPLICATION_CEA608)))
    }

    @Test
    fun onlyLinksWithoutAKnownExtensionAreRead() {
        val context: Context = RuntimeEnvironment.getApplication()
        val subtitles = listOf("a.vtt", "a.srt?x=1", "a.ass", "a.ssa", "a", "a.php").map { KmpSubtitle("https://x.example/$it", "en") }

        val source = context.getMediaSource(
            "https://x.example/v.mp4".toUri(),
            false,
            DefaultBandwidthMeter.getSingletonInstance(context),
            emptyMap(),
            subtitles,
        )

        assertEquals(
            listOf(
                MimeTypes.TEXT_VTT,
                MimeTypes.APPLICATION_SUBRIP,
                MimeTypes.TEXT_SSA,
                MimeTypes.TEXT_SSA,
                UNKNOWN_SUBTITLE_MIME,
                UNKNOWN_SUBTITLE_MIME,
            ),
            source.mediaItem.localConfiguration!!.subtitleConfigurations.map { it.mimeType },
        )
    }

    private companion object {
        const val VTT = "WEBVTT\n\n00:00:01.000 --> 00:00:02.500\nHello\n"
        const val SRT = "1\n00:00:01,000 --> 00:00:02,500\nHello\n"
        const val ASS = "[Script Info]\nScriptType: v4.00+\n\n[Events]\n" +
            "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:01.00,0:00:02.50,Default,,0,0,0,,Hello\n"
    }
}
