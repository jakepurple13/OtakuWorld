plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.notifications"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.notifications"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(commonLibs.urlencoder.lib)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
