plugins {
    `otaku-application`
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
    implementation(androidLibs.material)
    implementation(androidx.constraintlayout.constraintlayout)
    implementation(androidx.preference.preferenceKtx)
    implementation(platform(androidLibs.firebasePlatform))
    implementation(androidLibs.bundles.firebaseCrashLibs)

    implementation(androidLibs.gson)

    implementation(androidLibs.iconicsCore)
    implementation(Deps.materialTypeface)
    implementation(Deps.fontawesomeTypeface)

    implementation(projects.uiViews)
    implementation(projects.kmpmodels)
    implementation(projects.kmpuiviews.shell)
    implementation(projects.sourceUtilities.aniyomi)
    implementation(projects.sourceUtilities.cloudstream)
    implementation(androidLibs.fragmentCompose)
    implementation(projects.favoritesdatabase)
    implementation(projects.favoritesdatabase.supabaseIntegration)
    implementation(projects.sharedutils)

    implementation(commonLibs.bundles.roomLibs)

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
    implementation(commonLibs.bundles.datastoreLibs)

    implementation(androidLibs.bundles.media3)
    implementation(androidLibs.exoplayeruicompose)

    implementation(commonLibs.ktorAndroid)

    implementation(projects.animeworld.shared)

    testImplementation(TestDeps.junit)
    testImplementation(androidLibs.robolectric)
    testImplementation(composeBom)
    testImplementation(androidLibs.uiTestJunit4)
    debugImplementation(androidLibs.uiTestManifest)
    testImplementation(commonLibs.koin.test)
    testImplementation(projects.telemetry.android)
}
