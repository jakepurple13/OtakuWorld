package com.programmersbox.kmpuiviews

import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSBundle
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {
    @Test
    fun usesTheVersionOfTheBundle() {
        val folder = NSTemporaryDirectory().toPath() / "${NSUUID().UUIDString}.bundle"
        FileSystem.SYSTEM.createDirectories(folder)
        try {
            FileSystem.SYSTEM.write(folder / "Info.plist") {
                writeUtf8(
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <plist version="1.0"><dict>
                    <key>CFBundleShortVersionString</key><string>99.1.2</string>
                    </dict></plist>"""
                )
            }
            assertEquals("99.1.2", versionOf(NSBundle(path = folder.toString())))
        } finally {
            FileSystem.SYSTEM.deleteRecursively(folder)
        }
    }

    /** The bundle of a unit test has no version. */
    @Test
    fun fallsBackToTheBuildVersion() {
        assertEquals(BuildKonfig.VERSION_NAME_KMP, currentAppVersion())
    }
}
