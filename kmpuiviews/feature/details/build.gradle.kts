plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.details"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.details"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.material3.adaptive.navigation.suite)
                implementation(commonLibs.material3.window.size)
                implementation(commonLibs.material.kolor)
                implementation(commonLibs.kmpalette.core)
                implementation(projects.favoritesdatabase.supabaseIntegration)
                implementation(commonLibs.filekit.dialogs.compose)
                implementation(commonLibs.cmp.material3.adaptive.nav3)
            }
        }
    }
}
