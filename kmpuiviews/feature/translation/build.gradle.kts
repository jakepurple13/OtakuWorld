plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.translation"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.translation"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(commonLibs.material3.window.size)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.bundles.datastoreLibs)
            }
        }

        jvmMain {
            dependencies {
                implementation(desktopLibs.language.detector)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.ktorMock)
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
