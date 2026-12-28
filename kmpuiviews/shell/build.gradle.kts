plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.shell"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.shell"
    }

    jvm {
        compilerOptions {
            // Nucleus 3 tabs, satellites and dock
            optIn.add("dev.nucleusframework.window.ExperimentalNucleusApi")
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(libs.kotlinStLib)
                implementation(commonLibs.cmp.ui.util)
                implementation(commonLibs.material3.adaptive.navigation.suite)
                implementation(commonLibs.material3.window.size)
                implementation(commonLibs.material.kolor)
                implementation(commonLibs.ktorAuth)
                implementation(commonLibs.ktorLogging)
                implementation(commonLibs.ktorSerialization)
                implementation(commonLibs.ktorJson)
                implementation(commonLibs.ktorContentNegotiation)
                implementation(commonLibs.coroutinesCore)
                implementation(commonLibs.kmpalette.core)
                implementation(projects.favoritesdatabase)
                api(projects.kmpuiviews.feature.translation)
                api(projects.kmpuiviews.feature.screensaver)
                api(projects.kmpuiviews.feature.onboarding)
                api(projects.kmpuiviews.feature.favorite)
                api(projects.kmpuiviews.feature.details)
                api(projects.kmpuiviews.feature.dailyoverview)
                api(projects.kmpuiviews.feature.releasenotes)
                api(projects.kmpuiviews.feature.notifications)
                api(projects.kmpuiviews.feature.globalsearch)
                api(projects.kmpuiviews.feature.quickactions)
                api(projects.kmpuiviews.feature.settings)
                implementation(projects.kmpmodels.extensioninterfaces)
                implementation(projects.sharedutils.kmpextensionloader)
                implementation(projects.sharedutils.jsextensionloader)
                implementation(projects.favoritesdatabase.supabaseIntegration)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.roomRuntime)
                implementation(commonLibs.connectivity.core)
                implementation(commonLibs.connectivity.compose)
                implementation(commonLibs.filekit.dialogs.compose)
                implementation(commonLibs.aboutLibrariesCore)
                implementation(commonLibs.aboutLibrariesCompose)
                implementation(commonLibs.urlencoder.lib)
                implementation(commonLibs.dragselect)
                implementation(commonLibs.compottie)
                implementation(commonLibs.roomPaging)
                implementation(commonLibs.constraintlayout.compose.multiplatform)
                implementation(commonLibs.qrose)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(commonLibs.scanner)
                implementation(commonLibs.multiplatform.lifecycle.runtime.compose)
                implementation(commonLibs.materialAdaptiveCmp)
                implementation(commonLibs.materialAdaptiveLayoutCmp)
                implementation(commonLibs.materialAdaptiveLayoutNavCmp)
                implementation(commonLibs.reorderable)
                implementation(commonLibs.paging.compose.common)
                implementation(commonLibs.cmp.navigation3.ui)
                implementation(commonLibs.cmp.lifecycle.viewmodel.navigation3)
                implementation(commonLibs.cmp.navigationevent.compose)
                implementation(commonLibs.cmp.material3.adaptive.nav3)
            }
        }

        androidMain {
            dependencies {
                implementation(commonLibs.heatmap)
                implementation(commonLibs.kamel.decoder.image.bitmap.resizing)
                implementation(commonLibs.ktorAndroid)
                implementation(commonLibs.ktorOkHttp)
                implementation(androidx.browser.browser)
                implementation(androidLibs.androidBrowserHelper)
                implementation(project.dependencies.platform(androidLibs.firebasePlatform))
                implementation(androidLibs.firebaseAuth)
                implementation(androidLibs.playServices)
                implementation(androidLibs.firebase.perf)
                implementation(androidLibs.drawablePainter)
                implementation(androidLibs.glideCompose)
                implementation(androidLibs.landscapist.bom)
                implementation(androidLibs.landscapistGlide)
                implementation(androidLibs.landscapistPalette)
                implementation(androidLibs.landscapistPlaceholder)
                implementation(androidLibs.zoomable.peek.overlay)
                implementation(androidLibs.barcode.scanning)
                implementation(androidLibs.mlkit.genai.prompt)
                implementation(androidLibs.mlkit.genai.summarization)
                implementation(androidLibs.mlkit.genai.proofreading)
                implementation(androidLibs.mlkit.genai.rewriting)
                implementation(androidLibs.biometric)
                implementation(androidx.activity.activityKtx)
                implementation(androidLibs.lazyColumnScrollbar)
                implementation(androidLibs.workRuntime)
                implementation(androidLibs.koin.workmanager)
                implementation(androidx.paging.pagingCompose)
                implementation(androidLibs.lifecycleProcess)
                implementation(androidLibs.glance)
                implementation(androidLibs.glance.appwidget)
                implementation(androidLibs.glance.material3)
            }
        }

        iosMain {
            dependencies {
                implementation(commonLibs.moko.biometry)
                implementation(commonLibs.moko.biometry.compose)
            }
        }

        jvmMain {
            dependencies {
                implementation(commonLibs.heatmap)
                implementation(desktopLibs.core)
                implementation(desktopLibs.javase)
                implementation(desktopLibs.knotify)
                implementation(desktopLibs.kotlinx.coroutines.swing)
                implementation(desktopLibs.nucleus.system.color)
                implementation(desktopLibs.nucleus.window.material3)
                implementation(desktopLibs.nucleus.tray)
                implementation(desktopLibs.ksafe.biometrics)
                implementation(desktopLibs.language.detector)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.ktorMock)
                implementation(commonLibs.koin.test)
                implementation(commonLibs.androidx.room.sqlite)
                implementation(project.dependencies.platform(commonLibs.supabase.bom))
                implementation(commonLibs.supabase.auth)
                implementation(commonLibs.zipline)
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }

        if (AppInfo.includeIos(project)) {
            getByName("iosTest").dependencies {
                implementation(commonLibs.ktorMock)
            }

            // The test program's folder is its bundle, so this gives the tests a bundled example script and an app version.
            // The root build disables every task with "iosTest" in its name.
            val copyBundleFilesForTests by tasks.registering(Copy::class) {
                from("$rootDir/sharedutils/jsextensionloader/src/androidMain/res/raw/example_manga.js") {
                    into("js_extensions")
                }
                from("src/iosTest/Info.plist")
                into(layout.buildDirectory.dir("bin/iosSimulatorArm64/debugTest"))
                mustRunAfter("linkDebugTestIosSimulatorArm64")
            }
            tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
                dependsOn(copyBundleFilesForTests)
            }
        }

        val usesJvmMain by creating {
            dependsOn(commonMain.get())
            androidMain.get().dependsOn(this)
            jvmMain.get().dependsOn(this)
        }
    }
}

// NoTodoInIosMainTest reads these sources, so an edit to one has to run the test again.
tasks.named<Test>("jvmTest") {
    inputs.files(
        fileTree(rootDir) {
            include("**/src/iosMain/**/*.kt")
            exclude("**/build/**", "**/.*/**")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("iosMainSources")
}
