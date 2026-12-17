plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.releasenotes"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.releasenotes"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(commonLibs.androidx.navigation3.runtime)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.ktorMock)
                implementation(commonLibs.turbine)
                implementation(commonLibs.koin.test)
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}

ksp {
    arg("showcaseModuleId", "kmpuiviews-feature-releasenotes")
}
