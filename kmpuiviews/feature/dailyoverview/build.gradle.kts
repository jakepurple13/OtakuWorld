plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.dailyoverview"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.dailyoverview"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.androidx.navigation3.runtime)
            }
        }

        androidMain {
            dependencies {
                implementation(androidLibs.mlkit.genai.prompt)
                implementation(androidLibs.mlkit.genai.summarization)
                implementation(androidLibs.mlkit.genai.proofreading)
                implementation(androidLibs.mlkit.genai.rewriting)
            }
        }

        jvmMain {
            dependencies {
                // On-device LiteRT models on desktop (Koog has no JVM LiteRT client)
                implementation(desktopLibs.litertlm.jvm)
            }
        }

        val usesJvmMain by creating {
            dependsOn(commonMain.get())
            androidMain.get().dependsOn(this)
            jvmMain.get().dependsOn(this)
            dependencies {
                implementation(projects.kmpuiviews.koogintegration)
                implementation(commonLibs.koog.agents)
                implementation(commonLibs.koog.agents.additions)
            }
        }
    }
}

ksp {
    arg("showcaseModuleId", "kmpuiviews-feature-dailyoverview")
}
