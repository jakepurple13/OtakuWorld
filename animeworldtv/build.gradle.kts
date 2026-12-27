plugins {
    `otaku-application`
    // The list of libraries and their licenses
    id("com.mikepenz.aboutlibraries.plugin")
    id("com.mikepenz.aboutlibraries.plugin.android")
    id("kotlinx-serialization")
}

android {
    namespace = "com.programmersbox.animeworldtv"

    defaultConfig {
        applicationId = "com.programmersbox.animeworldtv"
    }

    testOptions.unitTests.isIncludeAndroidResources = true
}

// Sample clip for the built-in Example source, never in release.
androidComponents {
    onVariants { v ->
        if (v.buildType == "debug") {
            v.sources.assets?.addStaticSourceDirectory("../animeworld/src/examples/assets")
        }
    }
}

dependencies {
    implementation(platform(androidLibs.firebasePlatform))
    implementation(androidLibs.bundles.firebaseCrashLibs)

    implementation(projects.uiViews)
    implementation(projects.kmpmodels)
    implementation(projects.kmpuiviews.shell)
    implementation(projects.sourceUtilities.aniyomi)
    implementation(projects.sourceUtilities.cloudstream)
    implementation(projects.favoritesdatabase)
    implementation(projects.favoritesdatabase.supabaseIntegration)
    implementation(projects.sharedutils)
    // Signing in to sync. The errors tell what went wrong.
    implementation(platform(commonLibs.supabase.bom))
    implementation(commonLibs.supabase.auth)
    implementation(commonLibs.supabase.postgrest)
    // Whether the sync has a network
    implementation(commonLibs.connectivity.core)

    //Custom Libraries
    implementation(Deps.jakepurple13Libs)
    val composeBom = platform(androidLibs.composePlatform)
    implementation(composeBom)
    // Phone Material 3 components are not for TV screens: they have no TV focus styling
    implementation(androidLibs.bundles.composeTv)
    implementation(androidLibs.composeFoundation)
    implementation(androidLibs.tv.material)
    // Only the colors of the shared banners and the window size that shared code reads
    implementation(androidLibs.materialYou)
    implementation(androidLibs.materialWindow)
    implementation(commonLibs.kmpalette.core)
    // Only to clear its cache. The shared code loads images with it.
    implementation(androidLibs.glide)
    implementation(commonLibs.material.kolor)
    implementation(commonLibs.bundles.datastoreLibs)

    implementation(androidLibs.bundles.media3)
    implementation(androidLibs.exoplayeruicompose)

    implementation(commonLibs.ktorAndroid)
    // Downloads the AI models
    implementation(commonLibs.ktorOkHttp)
    // The server for linked phones
    implementation(commonLibs.ktorNetwork)
    implementation(commonLibs.ktorWebsockets)

    implementation(commonLibs.aboutLibrariesCore)
    implementation(commonLibs.qrose)
    // zxing, for QR codes with a lot of text: qrose makes them too dense for a camera
    implementation(desktopLibs.core)

    implementation(projects.animeworld.shared)

    testImplementation(TestDeps.junit)
    testImplementation(androidLibs.robolectric)
    testImplementation(androidLibs.workTesting)
    testImplementation(commonLibs.ktorCio)
    testImplementation(commonLibs.ktorMock)
    testImplementation(composeBom)
    testImplementation(androidLibs.uiTestJunit4)
    debugImplementation(androidLibs.uiTestManifest)
    testImplementation(commonLibs.koin.test)
    testImplementation(projects.telemetry.android)
    testImplementation(commonLibs.roomRuntime)
    // The databases. Android's library only runs on Android.
    testRuntimeOnly("androidx.sqlite:sqlite-bundled-jvm:${commonLibs.versions.sqlite.get()}")
}

configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude("androidx.sqlite", "sqlite-bundled-android")
}
