plugins {
    `otaku-application`
    id("com.mikepenz.aboutlibraries.plugin")
    id("com.mikepenz.aboutlibraries.plugin.android")
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.firebase.performance)
    id("androidx.baselineprofile")
}

android {
    namespace = "com.programmersbox.animeworld"

    defaultConfig {
        applicationId = "com.programmersbox.animeworld"

        providers.gradleProperty("releaseAbis").orNull?.let { abis ->
            ndk { abiFilters += abis.split(",") }
        }
    }

    buildFeatures {
        dataBinding = true
        viewBinding = true
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            //For testing
            if (System.getenv("CI") == null)
                signingConfig = signingConfigs.getByName("debug")
        }
    }

    // The APK is sideloaded from GitHub, so compress dex and native libs to shrink the download.
    // Costs extra install-time extraction and on-disk space.
    packaging {
        dex.useLegacyPackaging = true
        jniLibs.useLegacyPackaging = true
    }
}

baselineProfile {
    mergeIntoMain = true
    // Generate from noFirebase only: `full` needs google-services.json, which CI does not have.
    // The merged profile in src/main still ships with every flavor.
    variants {
        create("noFirebase") {
            from(project(":AnimeWorldbaselineprofile"))
        }
    }
}

// Sample clip for the built-in Example source: debug and the baseline-profile build types only, never release.
androidComponents {
    onVariants { v ->
        val buildType = v.buildType.orEmpty()
        if (buildType == "debug" || buildType.startsWith("nonMinified") || buildType.startsWith("benchmark")) {
            v.sources.assets?.addStaticSourceDirectory("src/examples/assets")
        }
    }
}

dependencies {
    implementation(androidLibs.material)
    implementation(androidx.constraintlayout.constraintlayout)
    implementation(androidx.preference.preferenceKtx)
    implementation(platform(androidLibs.firebasePlatform))
    implementation(androidLibs.bundles.firebaseCrashLibs)
    implementation(androidx.recyclerview.recyclerview)
    testImplementation(TestDeps.junit)
    androidTestImplementation(TestDeps.androidJunit)
    androidTestImplementation(TestDeps.androidEspresso)

    implementation(androidLibs.fileChooser)
    implementation(androidLibs.slideToAct)

    implementation(androidx.mediarouter.mediarouter)

    //Commenting out since it's no longer being worked on
    //implementation(libs.torrentStream)

    implementation(androidLibs.gson)

    implementation(androidLibs.iconicsCore)
    implementation(Deps.materialTypeface)
    implementation(Deps.fontawesomeTypeface)

    implementation(projects.uiViews)
    implementation(projects.kmpmodels)
    implementation(projects.kmpuiviews.xr)
    implementation(androidLibs.androidx.compose.xr)
    // R8 needs to see these classes. The headset provides them, so they must not be in the APK.
    compileOnly(androidLibs.android.extensions.xr)
    implementation(projects.sourceUtilities.aniyomi)
    implementation(projects.sourceUtilities.cloudstream)
    implementation(androidLibs.fragmentCompose)
    implementation(projects.favoritesdatabase)
    implementation(projects.favoritesdatabase.supabaseIntegration)
    implementation(projects.sharedutils)

    implementation(commonLibs.bundles.roomLibs)
    ksp(commonLibs.roomCompiler)

    implementation(androidLibs.castFramework)

    implementation(androidLibs.glide)
    ksp(androidLibs.glideCompiler)

    // Excludes the support library because it"s already included by Glide.
    implementation(androidLibs.glideRecyclerview) { isTransitive = false }

    //implementation(libs.superForwardView)

    //Custom Libraries
    implementation(Deps.jakepurple13Libs)
    val composeBom = platform(androidLibs.composePlatform)
    implementation(composeBom)
    implementation(androidLibs.bundles.compose)
    implementation(androidLibs.composeViewBinding)
    implementation(commonLibs.bundles.datastoreLibs)

    implementation(androidLibs.bundles.media3)

    implementation(commonLibs.ktorAndroid)

    implementation(projects.animeworld.shared)

    implementation(androidx.profileinstaller.profileinstaller)
}

// Debug/noFirebase only: navigation graph asset for Settings › Developer › Navigation map.
navGraph("animeworld")
