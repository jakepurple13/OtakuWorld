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
                }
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
