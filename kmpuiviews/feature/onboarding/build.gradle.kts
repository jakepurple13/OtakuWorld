plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.onboarding"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.onboarding"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(commonLibs.material3.window.size)
                implementation(projects.favoritesdatabase)
                implementation(projects.favoritesdatabase.supabaseIntegration)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.material.kolor)
                implementation(commonLibs.filekit.dialogs.compose)
            }
        }
    }
}
