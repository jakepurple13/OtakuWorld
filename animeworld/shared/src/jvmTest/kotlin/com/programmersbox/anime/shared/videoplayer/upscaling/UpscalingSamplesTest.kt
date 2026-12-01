package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UpscalingSamplesTest {
    private val dir = File("src/commonMain/composeResources/drawable")
    private val names = mapOf(
        Upscaling.Off to "upscaling_sample_off",
        Upscaling.Fsr to "upscaling_sample_fsr",
        Upscaling.Anime4k to "upscaling_sample_anime4k",
    )

    private fun fileFor(name: String) = listOf("webp", "png").map { File(dir, "$name.$it") }.firstOrNull { it.exists() }

    @Test
    fun samplesExistAt960x540() {
        for ((mode, name) in names) {
            val file = fileFor(name)
            assertNotNull(file, "$mode sample missing")
            val image = Image.makeFromEncoded(file.readBytes())
            assertEquals(960, image.width, "$mode width")
            assertEquals(540, image.height, "$mode height")
        }
    }

    /** Regenerates the committed samples: `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingSamplesTest" -Dupscaling.generate=true` */
    @Test
    fun generate() {
        if (System.getProperty("upscaling.generate") != "true") return
        val frame = UpscalingSampleFrame.draw()
        for ((mode, name) in names) {
            val out = DesktopUpscaler.render(mode, frame, 960, 540)
            val webp = out.encodeToData(EncodedImageFormat.WEBP, 90)
            val (data, ext) = if (webp != null) webp to "webp" else checkNotNull(out.encodeToData(EncodedImageFormat.PNG)) to "png"
            dir.mkdirs()
            File(dir, "$name.$ext").writeBytes(data.bytes)
            assertTrue(data.size > 0)
        }
    }
}
