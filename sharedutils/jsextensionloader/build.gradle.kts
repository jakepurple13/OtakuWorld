plugins {
    `otaku-multiplatform`
    id("kotlinx-serialization")
}

otakuDependencies {
    androidPackageName = "com.programmersbox.jsextensionloader"
}

kotlin {
    android {
        namespace = "com.programmersbox.jsextensionloader"
        androidResources {
            enable = true
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlinStLib)
                implementation(commonLibs.coroutinesCore)
                implementation(commonLibs.kotlinxSerialization)
                implementation(commonLibs.zipline)
                implementation(commonLibs.ktorCore)
                implementation(commonLibs.ktorContentNegotiation)
                implementation(commonLibs.ktorJson)
                implementation(projects.kmpmodels.extensioninterfaces)
                implementation(projects.datastore)
                implementation(project.dependencies.platform(commonLibs.koin.bom))
                implementation(commonLibs.koinCores)
            }
        }

        androidMain {
            dependencies {
                implementation(commonLibs.ktorAndroid)
                implementation(androidLibs.workRuntimeKtx)
                implementation(androidLibs.androidCore)
            }
        }

        jvmMain {
            dependencies {
                implementation(commonLibs.ktorOkHttp)
                implementation(desktopLibs.kotlin.multiplatform.appdirs)
            }
        }

        iosMain {
            dependencies {
                implementation(iosLibs.ktorDarwin)
            }
        }

        if (AppInfo.includeIos(project)) {
            iosTest {
                dependencies {
                    implementation(kotlin("test"))
                    implementation(commonLibs.coroutinesTest)
                    implementation(commonLibs.ktorMock)
                }
            }

            // The iOS tests read the example scripts from this folder. The simulator only passes on
            // variables that carry the SIMCTL_CHILD_ prefix.
            val moduleDirectory = projectDir.absolutePath
            tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
                environment("SIMCTL_CHILD_JS_EXTENSION_MODULE_DIR", moduleDirectory)
            }
        }

        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(kotlin("test-junit"))
                implementation(commonLibs.coroutinesTest)
                implementation(commonLibs.ktorMock)
                implementation(commonLibs.datastorePref)
            }
        }
    }
}
