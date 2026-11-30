package com.programmersbox.anime.shared.videoplayer

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DesktopPictureZoomTest {
    private val screen = Size(3440f, 1440f)
    private val video = Size(1920f, 1080f)

    @Test
    fun zoomKeys() {
        assertEquals(ZoomKey.Cycle, zoomKeyFor(Key.Z, shift = false))
        assertEquals(ZoomKey.Reset, zoomKeyFor(Key.Z, shift = true))
        assertEquals(ZoomKey.In, zoomKeyFor(Key.Equals, shift = false))
        assertEquals(ZoomKey.In, zoomKeyFor(Key.Equals, shift = true))
        assertEquals(ZoomKey.In, zoomKeyFor(Key.Plus, shift = false))
        assertEquals(ZoomKey.In, zoomKeyFor(Key.NumPadAdd, shift = false))
        assertEquals(ZoomKey.Out, zoomKeyFor(Key.Minus, shift = false))
        assertEquals(ZoomKey.Out, zoomKeyFor(Key.NumPadSubtract, shift = false))
    }

    @Test
    fun zeroStaysAJumpKey() {
        assertNull(zoomKeyFor(Key.Zero, shift = false))
        assertNull(zoomKeyFor(Key.NumPad0, shift = false))
        assertNull(zoomKeyFor(Key.F, shift = false))
    }

    @Test
    fun scrollUpZoomsIn() {
        assertEquals(1.1f, scrollZoomRatio(-1f))
        assertEquals(1f / 1.1f, scrollZoomRatio(1f), 0.0001f)
    }

    @Test
    fun levelIsRelativeToFit() {
        assertEquals(1f, fitLevel(screen, video, PictureSize.Default), 0.0001f)
        assertEquals(1.2f, fitLevel(screen, video, PictureSize(zoom = 1.2f)), 0.0001f)
        assertEquals(fillZoom(screen, video), fitLevel(screen, video, PictureSize(PicturePreset.Fill)), 0.0001f)
        // 1:1 of a 1080p video on a 1440 px high screen is 1920 / 2560 of Fit.
        assertEquals(0.75f, fitLevel(screen, video, PictureSize(PicturePreset.Original)), 0.0001f)
        assertEquals(1f, fitLevel(screen, video, PictureSize(PicturePreset.Stretch)), 0.0001f)
    }

    @Test
    fun keyZoomStepsTenPointsAndClamps() {
        assertEquals(PictureSize(PicturePreset.Fit, 1.1f), keyZoom(1f, ZOOM_KEY_STEP))
        assertEquals(PictureSize.Default, keyZoom(1.1f, -ZOOM_KEY_STEP))
        assertEquals(PictureSize(PicturePreset.Fit, 1.44f), keyZoom(1.34375f, ZOOM_KEY_STEP))
        assertEquals(PictureSize(PicturePreset.Fit, 3f), keyZoom(2.95f, ZOOM_KEY_STEP))
        assertEquals(PictureSize(PicturePreset.Fit, 0.5f), keyZoom(0.55f, -ZOOM_KEY_STEP))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun sourceChangeKeepsSizeAndSwitchButResetsPan() = runComposeUiTest {
        var source by mutableStateOf<Any>("episode 1")
        lateinit var zoom: PictureZoomState
        // A null show URL keeps the store out of the test; the keying is the same.
        setContent { MaterialTheme { zoom = rememberPictureZoom(source, showUrl = null) } }
        runOnIdle {
            zoom.place(screen, video)
            zoom.change(PictureSize(PicturePreset.Fit, 2f))
            zoom.setRemember(false)
            zoom.panBy(Offset(300f, 100f))
        }
        runOnIdle { assertEquals(Offset(300f, 100f), zoom.pan) }
        val before = zoom

        source = "episode 2"
        waitForIdle()

        runOnIdle {
            assertSame(before, zoom)
            assertEquals(PictureSize(PicturePreset.Fit, 2f), zoom.size)
            assertFalse(zoom.rememberSize)
            assertEquals(Offset.Zero, zoom.pan)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun smallWheelStepsAccumulatePastTheFitSnap() = runComposeUiTest {
        lateinit var zoom: PictureZoomState
        setContent { MaterialTheme { zoom = rememberPictureZoom("episode", showUrl = null) } }
        runOnIdle {
            zoom.place(screen, video)
            // Trackpad deltas are fractions of a notch; each step alone stays inside the 4% Fit snap.
            repeat(10) { assertTrue(zoom.zoomAt(1.01f, Offset(screen.width / 2f, screen.height / 2f))) }
        }
        runOnIdle {
            assertEquals(PicturePreset.Fit, zoom.size.preset)
            assertEquals(1.1046f, zoom.size.zoom, 0.001f)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun keyAfterWheelStartsFromTheShownLevel() = runComposeUiTest {
        lateinit var zoom: PictureZoomState
        setContent { MaterialTheme { zoom = rememberPictureZoom("episode", showUrl = null) } }
        runOnIdle {
            zoom.place(screen, video)
            // Snapped back to Fit: the unsnapped level is 1.03, but a key press must not continue from it.
            repeat(3) { zoom.zoomAt(1.01f, Offset(screen.width / 2f, screen.height / 2f)) }
            assertEquals(PictureSize.Default, zoom.size)
            zoom.onKey(ZoomKey.In)
            zoom.zoomAt(1.01f, Offset(screen.width / 2f, screen.height / 2f))
            assertEquals(PicturePreset.Fit, zoom.size.preset)
            assertEquals(1.111f, zoom.size.zoom, 0.0001f)
        }
    }

    @Test
    fun hudText() {
        assertEquals("Fit", pictureHudText(PictureSize.Default))
        assertEquals("Fill", pictureHudText(PictureSize(PicturePreset.Fill)))
        assertEquals("1:1", pictureHudText(PictureSize(PicturePreset.Original)))
        assertEquals("130%", pictureHudText(PictureSize(PicturePreset.Fit, 1.3f)))
    }
}
