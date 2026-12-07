package com.programmersbox.novelworldbaselineprofile

import androidx.test.platform.app.InstrumentationRegistry

internal val targetAppId: String =
    InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: error("targetAppId instrumentation arg missing")
