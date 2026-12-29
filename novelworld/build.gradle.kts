plugins {
    `otaku-application`
    id("com.mikepenz.aboutlibraries.plugin")
    id("com.mikepenz.aboutlibraries.plugin.android")
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.firebase.performance)
    id("androidx.baselineprofile")
}

android {
    namespace = "com.programmersbox.novelworld"

    defaultConfig {
        applicationId = "com.programmersbox.novelworld"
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
}

baselineProfile {
    mergeIntoMain = true
    // Generate from noFirebase only: `full` needs google-services.json, which CI does not have.
    // The merged profile in src/main still ships with every flavor.
    variants {
        create("noFirebase") {
            from(project(":NovelWorldbaselineprofile"))
        }
    }
}

dependencies {
    implementation(androidLibs.material)
    implementation(androidx.preference.preference)
    implementation(androidx.recyclerview.recyclerview)
    implementation(androidx.constraintlayout.constraintlayout)
    testImplementation(TestDeps.junit)
    androidTestImplementation(TestDeps.androidJunit)
    androidTestImplementation(TestDeps.androidEspresso)

    implementation(androidLibs.iconicsCore)
    implementation(Deps.materialTypeface)

    implementation(projects.uiViews)
    implementation(projects.kmpmodels)
    implementation(projects.kmpuiviews.xr)
    // R8 needs to see these classes. The headset provides them, so they must not be in the APK.
    compileOnly(androidLibs.android.extensions.xr)
    implementation(projects.favoritesdatabase)
    implementation(projects.sharedutils)

    implementation(commonLibs.bundles.roomLibs)
    ksp(commonLibs.roomCompiler)

    implementation(platform(androidLibs.firebasePlatform))
    implementation(androidLibs.bundles.firebaseCrashLibs)
    val composeBom = platform(androidLibs.composePlatform)
    implementation(composeBom)
    implementation(androidLibs.bundles.compose)

    implementation(androidx.datastore.datastore)
    implementation(androidx.datastore.datastorePreferences)

    //Custom Libraries
    implementation(Deps.jakepurple13Libs)

    implementation(commonLibs.ktorAndroid)

    implementation(projects.novelworld.shared)
    implementation(projects.sourceUtilities.lnreader)

    implementation(androidx.profileinstaller.profileinstaller)
}

// Debug/noFirebase only: navigation graph asset for Settings › Developer › Navigation map.
navGraph("novelworld")
