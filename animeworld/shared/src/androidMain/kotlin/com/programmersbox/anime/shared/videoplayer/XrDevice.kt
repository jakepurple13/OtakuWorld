package com.programmersbox.anime.shared.videoplayer

import android.content.Context

/** Whether this is an Android XR device, where the app is a floating window: it never rotates and has no brightness of its own. */
internal fun Context.isXrDevice(): Boolean = packageManager.hasSystemFeature("android.software.xr.api.spatial")
