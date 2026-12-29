package com.programmersbox.kmpuiviews

import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSBundle
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {
    private fun <T> withBundle(vararg versions: Pair<String, String>, check: (NSBundle) -> T): T {
        val folder = NSTemporaryDirectory().toPath() / "${NSUUID().UUIDString}.bundle"
        FileSystem.SYSTEM.createDirectories(folder)
        try {
            FileSystem.SYSTEM.write(folder / "Info.plist") {
                writeUtf8(
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <plist version="1.0"><dict>
                    ${versions.joinToString("") { (key, value) -> "<key>$key</key><string>$value</string>" }}
                    </dict></plist>"""
                )
            }
            return check(NSBundle(path = folder.toString()))
        } finally {
            FileSystem.SYSTEM.deleteRecursively(folder)
        }
    }

    @Test
    fun usesTheVersionOfTheBundle() =
        assertEquals("99.1.2", withBundle("CFBundleShortVersionString" to "99.1.2", check = ::versionOf))

    /** Updates are compared by numbers, so only what is shown has the suffix of a nightly. */
    @Test
    fun aNightlyShowsItsSuffix() = withBundle(
        "CFBundleShortVersionString" to "99.1.2",
        "OtakuFullVersion" to "99.1.2-alpha.20261230.0000",
    ) {
        assertEquals("99.1.2-alpha.20261230.0000", fullVersionOf(it))
        assertEquals("99.1.2", versionOf(it))
    }

    @Test
    fun withoutAFullVersionTheOtherOneIsShown() {
        assertEquals("99.1.2", withBundle("CFBundleShortVersionString" to "99.1.2", check = ::fullVersionOf))
        assertEquals("99.1.2", withBundle("CFBundleShortVersionString" to "99.1.2", "OtakuFullVersion" to "", check = ::fullVersionOf))
    }

    /** The bundle of a unit test has no version. */
    @Test
    fun fallsBackToTheBuildVersion() {
        assertEquals(BuildKonfig.VERSION_NAME_KMP, currentAppVersion())
    }
}
