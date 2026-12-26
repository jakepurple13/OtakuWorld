package com.programmersbox.anime.shared.videoplayer

import androidx.media3.common.Format
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.programmersbox.anime.shared.downloads.SubtitleFormat
import com.programmersbox.anime.shared.downloads.subtitleFormat

/** Our own type for a sidecar subtitle whose link doesn't name its format; only [SidecarSubtitleParserFactory] knows it. */
internal const val UNKNOWN_SUBTITLE_MIME = "text/x-unknown-subtitle"

/** Media3's parsers, plus one for [UNKNOWN_SUBTITLE_MIME] that picks among them once the file is loaded. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SidecarSubtitleParserFactory : SubtitleParser.Factory {
    private val default = DefaultSubtitleParserFactory()

    override fun supportsFormat(format: Format): Boolean =
        format.sampleMimeType == UNKNOWN_SUBTITLE_MIME || default.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int =
        if (format.sampleMimeType == UNKNOWN_SUBTITLE_MIME) SNIFFED_CUE_REPLACEMENT_BEHAVIOR else default.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser =
        if (format.sampleMimeType == UNKNOWN_SUBTITLE_MIME) SniffingSubtitleParser(format, default) else default.create(format)
}

/** Asked for before the file is loaded; the VTT, SRT and ASS parsers all use this one. */
private const val SNIFFED_CUE_REPLACEMENT_BEHAVIOR = Format.CUE_REPLACEMENT_BEHAVIOR_MERGE

/** Reads a whole subtitle file with the parser its first bytes call for. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class SniffingSubtitleParser(private val format: Format, private val parsers: SubtitleParser.Factory) : SubtitleParser {
    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>,
    ) {
        val file = ParsableByteArray(data, offset + length).apply { position = offset }
        val charset = file.readUtfCharsetFromBom() ?: Charsets.UTF_8
        var start = file.position
        val found = subtitleFormat("", file.readString(minOf(file.bytesLeft(), 64), charset))
        if (found == SubtitleFormat.Vtt) {
            // The VTT parser wants its header on the first line. The other two skip blank lines, and need the byte order mark.
            while (data[start].toInt().toChar().isWhitespace()) start++
        } else {
            start = offset
        }
        parsers.create(format.buildUpon().setSampleMimeType(found.mime).build())
            .parse(data, start, offset + length - start, outputOptions, output)
    }

    override fun getCueReplacementBehavior(): Int = SNIFFED_CUE_REPLACEMENT_BEHAVIOR
}
