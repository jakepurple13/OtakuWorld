plugins {
    `otaku-multiplatform`
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    id("kotlinx-serialization")
}

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.programmersbox.manga.pagetranslate"
        optimization {
            consumerKeepRules.publish = true
            consumerKeepRules.files.add(project.file("consumer-rules.pro"))
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinStLib)
            implementation(projects.kmpuiviews)
            implementation(projects.kmpmodels)
            implementation(compose.runtime)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(commonLibs.kotlinxSerialization)
            implementation(commonLibs.coroutinesCore)
            implementation(commonLibs.ktorCore)
            // User readers are imported from picked files.
            implementation(commonLibs.filekit.core)
            // NewSettingsHandling's handlers expose DataStore types.
            implementation(commonLibs.datastore)
            // Convention plugin adds Koin unversioned; BOM supplies the version.
            implementation(project.dependencies.platform(commonLibs.koin.bom))
            implementation(commonLibs.koinCores)
        }

        // Shared JVM + Android code (ONNX stages), same pattern as :mihonsupport.
        androidMain {
            kotlin.srcDir("src/jvmAndroidMain/kotlin")
            dependencies {
                implementation(androidLibs.onnxruntime.android)
                implementation(androidLibs.koin.android)
                implementation(commonLibs.ktorOkHttp)
            }
        }

        jvmMain {
            kotlin.srcDir("src/jvmAndroidMain/kotlin")
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(desktopLibs.onnxruntime)
                implementation(commonLibs.ktorOkHttp)
            }
        }

        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(commonLibs.coroutinesTest)
            implementation(commonLibs.ktorMock)
            implementation(commonLibs.ktorOkHttp)
        }
    }
}

// Model tests download real models; they run only with -Potaku.modelTests=true.
tasks.named<Test>("jvmTest") {
    providers.gradleProperty("otaku.modelTests").orNull?.let { systemProperty("otaku.modelTests", it) }
    systemProperty("otaku.modelDir", layout.buildDirectory.dir("test-models").get().asFile.absolutePath)
}
