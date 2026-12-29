package com.programmersbox.kmpuiviews.testing

import com.programmersbox.kmpuiviews.PlatformFeatures

/** A platform that has everything, as Android and desktop do. */
val EveryPlatformFeature = PlatformFeatures(
    backup = true,
    biometrics = true,
    downloads = true,
    packageCatalogs = true,
    selfUpdate = true,
    chapterNotifications = true,
    aiModels = true,
    translation = true,
    cloudSync = true,
    qrScanning = true,
    libraryCredits = true,
    debugMenu = true,
)

/** A platform that has none of them, as iOS starts out. */
val NoPlatformFeature = PlatformFeatures(
    backup = false,
    biometrics = false,
    downloads = false,
    packageCatalogs = false,
    selfUpdate = false,
    chapterNotifications = false,
    aiModels = false,
    translation = false,
    cloudSync = false,
    qrScanning = false,
    libraryCredits = false,
    debugMenu = false,
)
