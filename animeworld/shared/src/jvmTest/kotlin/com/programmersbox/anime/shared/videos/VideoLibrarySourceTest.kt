package com.programmersbox.anime.shared.videos

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.anime.shared.AnimeDesktopSettings
import com.programmersbox.anime.shared.downloads.sidecarIndexName
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.anime.shared.subtitlegen.TestDesktopSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoLibrarySourceTest {
    @Test
    fun libraryListsVideosButNotDashTempTracks() {
        val dir = Files.createTempDirectory("library").toFile()
        try {
            dir.resolve("Show/Ep 1.mp4").apply { parentFile.mkdirs(); writeText("v") }
            dir.resolve("Show/Ep 2.mp4.part.tracks/video.mp4").apply { parentFile.mkdirs(); writeText("v") }
            dir.resolve("Show/Ep 2.mp4.part.tracks/audio.mp4").writeText("a")
            dir.resolve("Show/Ep 2.mp4.part").writeText("p")

            assertEquals(listOf("Ep 1.mp4"), libraryVideoFiles(dir).map { it.name }.toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deleteRemovesSubtitleSidecarsAndIndex() {
        val dir = Files.createTempDirectory("library").toFile()
        try {
            val video = dir.resolve("Ep 1.mp4").apply { writeText("v") }
            val other = dir.resolve("Ep 2.mp4").apply { writeText("v") }
            val otherSub = dir.resolve("Ep 2.0.English.vtt").apply { writeText("w") }
            dir.resolve("Ep 1.otaku.json").writeText("{}")
            dir.resolve("Ep 1.0.English.vtt").writeText("w")
            dir.resolve("Ep 1.1.Spanish.vtt").writeText("w")
            dir.resolve(sidecarIndexName("Ep 1")).writeText("[]")

            deleteWithSidecars(video)

            assertEquals(listOf(other.name, otherSub.name).sorted(), dir.list().orEmpty().sorted())
            assertFalse(video.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun otherVideoListsItsSidecarLabels() {
        val root = Files.createTempDirectory("library-labels").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val testSettings = TestDesktopSettings(root.resolve("store").apply { mkdirs() }, scope)
        try {
            val other = root.resolve("other").apply { mkdirs() }
            other.resolve("Movie.mkv").writeText("v")
            other.resolve("Movie.0.English.vtt").writeText("w")
            val settings = testSettings.settings
            runBlocking {
                settings.downloadsDirectory.set(root.resolve("downloads").absolutePath)
                settings.includeOtherFolders.set(true)
                settings.extraLibraryFolders.set(setOf(other.absolutePath))
                settings.disabledLibraryFolders.set(AnimeDesktopSettings.DEFAULT_LIBRARY_FOLDERS.toSet())
            }
            val source = VideoLibrarySource(settings, AppDirs { appName = "AnimeWorldTest"; appAuthor = "test" }, SubtitleFallbackDirs(root.resolve("fallback")))

            val row = runBlocking { withTimeout(30_000) { source.observeVideos().first().single() } }

            assertFalse(row.isDownload)
            assertEquals(listOf("English"), row.subtitleLabels)
        } finally {
            testSettings.close()
            scope.cancel()
            root.deleteRecursively()
        }
    }

    @Test
    fun resumePositionWorksForLongPathsAndReadsOldShortKeys() {
        val prefs = Preferences.userRoot().node("otakuworld-test-${UUID.randomUUID()}")
        try {
            val longPath = "/Users/someone/Downloads/AnimeWorld/" + "A Very Long Anime Title ".repeat(4) + "/Episode 12.mp4"
            assertTrue(longPath.length > Preferences.MAX_KEY_LENGTH)
            assertEquals(0L, prefs.getResumePosition(longPath))
            prefs.putResumePosition(longPath, 42_000L)
            assertEquals(42_000L, prefs.getResumePosition(longPath))

            // A short path saved under the old path key is still found, and the hashed key wins once written.
            val shortPath = "/tmp/Ep 1.mp4"
            prefs.putLong(shortPath, 7_000L)
            assertEquals(7_000L, prefs.getResumePosition(shortPath))
            prefs.putResumePosition(shortPath, 9_000L)
            assertEquals(9_000L, prefs.getResumePosition(shortPath))
        } finally {
            prefs.removeNode()
        }
    }
}
