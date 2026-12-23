package com.programmersbox.kmpuiviews.domain.dailyoverview

/** Gemini Nano feature state, mirroring ML Kit's FeatureStatus without the Android dependency. */
enum class NanoFeatureStatus { Available, Downloadable, Downloading, Unavailable }

fun NanoFeatureStatus.toEngineStatus(
    downloadingReason: String = "Downloading Gemini Nano",
): EngineStatus = when (this) {
    NanoFeatureStatus.Available -> EngineStatus.Ready
    NanoFeatureStatus.Downloadable -> EngineStatus.NeedsSetup(downloadingReason)
    NanoFeatureStatus.Downloading -> EngineStatus.NeedsSetup(downloadingReason, downloading = true)
    NanoFeatureStatus.Unavailable -> EngineStatus.Unavailable
}
