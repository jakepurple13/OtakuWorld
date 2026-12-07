plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.screensaver"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.screensaver"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.bundles.datastoreLibs)
            }
        }
    }
}
