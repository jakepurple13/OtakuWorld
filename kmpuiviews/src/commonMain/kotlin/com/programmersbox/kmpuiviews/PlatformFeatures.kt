package com.programmersbox.kmpuiviews

/**
 * What this platform can do. Screens take it as a parameter and leave out the entries for what is missing, so nobody
 * can reach something that isn't built. Turn a flag on together with the work that makes it true.
 */
data class PlatformFeatures(
    /** Writing and restoring backup files. */
    val backup: Boolean,
    /** Locking the app or a list behind a fingerprint, a face or a PIN. */
    val biometrics: Boolean,
    /** Saving chapters and episodes, and the pages that list them. */
    val downloads: Boolean,
    /** Browsing, installing, updating and sharing packaged extensions. Importing a script doesn't need it. */
    val packageCatalogs: Boolean,
    /**
     * Installing a new version of the app from inside the app. This is about the ability, not the screen: desktop has
     * it in its toolbar, while [selfUpdateSupported] is only true where the Update screen installs.
     */
    val selfUpdate: Boolean,
    /** Checking favorites for new chapters, in the background or by hand, and posting or scheduling notifications. */
    val chapterNotifications: Boolean,
    /** Downloading and choosing AI models. */
    val aiModels: Boolean,
    /** Translating pages, chapters and descriptions, and the models for it. */
    val translation: Boolean,
    /** Signing in to an account and syncing with it. */
    val cloudSync: Boolean,
    /** Reading a QR code with the camera or from a picture. Showing one doesn't need it. */
    val qrScanning: Boolean,
    /** Listing the open-source libraries in the app. The list has to be generated for the platform. */
    val libraryCredits: Boolean,
    /** The debug menu, which only debug builds offer. */
    val debugMenu: Boolean,
)

expect val platformFeatures: PlatformFeatures
