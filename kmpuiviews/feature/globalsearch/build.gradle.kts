plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.globalsearch"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.globalsearch"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(commonLibs.connectivity.core)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.koin.test)
                implementation(commonLibs.cmp.ui.test)
                implementation(commonLibs.cmp.navigationevent.compose)
                implementation(commonLibs.material3.window.size)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
