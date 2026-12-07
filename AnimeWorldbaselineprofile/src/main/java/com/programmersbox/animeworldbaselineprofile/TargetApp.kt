package com.programmersbox.animeworldbaselineprofile

import androidx.test.platform.app.InstrumentationRegistry

internal val targetAppId: String =
    InstrumentationRegistry.getArguments().getString("androidx.benchmark.targetPackageName")
        ?: error("androidx.benchmark.targetPackageName instrumentation arg missing (set by the baselineprofile plugin)")
