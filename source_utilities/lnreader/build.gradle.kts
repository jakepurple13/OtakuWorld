plugins {
    `otaku-multiplatform`
    id("kotlinx-serialization")
}

otakuDependencies {
    androidPackageName = "com.programmersbox.lnreader"
}

kotlin {
    android {
        namespace = "com.programmersbox.lnreader"
        withHostTestBuilder {}
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlinStLib)
                implementation(commonLibs.coroutinesCore)
                implementation(commonLibs.kotlinxSerialization)
            }
        }

        androidMain {
            kotlin.srcDir("src/jvmAndroidShared/kotlin")
            resources.srcDir("src/jvmAndroidShared/resources")
            dependencies {
                implementation(commonLibs.zipline)
                implementation(androidLibs.okhttpLib)
                implementation(projects.sharedutils.jsextensionloader)
            }
        }

        jvmMain {
            kotlin.srcDir("src/jvmAndroidShared/kotlin")
            resources.srcDir("src/jvmAndroidShared/resources")
            dependencies {
                implementation(commonLibs.zipline)
                implementation(androidLibs.okhttpLib)
                implementation(projects.sharedutils.jsextensionloader)
            }
        }

        getByName("androidHostTest") {
            kotlin.srcDir("src/jvmAndroidSharedTest/kotlin")
            dependencies {
                implementation(commonLibs.kotlin.test)
                implementation(androidLibs.okhttpMockWebServer)
            }
        }

        jvmTest {
            kotlin.srcDir("src/jvmAndroidSharedTest/kotlin")
            dependencies {
                implementation(commonLibs.kotlin.test)
                implementation(kotlin("test-junit"))
                implementation(commonLibs.coroutinesTest)
                implementation(androidLibs.okhttpMockWebServer)
            }
        }
    }
}

// LnPluginFixture downloads its plugins once into the Gradle user home; the -P override exists for offline checks.
tasks.named<Test>("jvmTest") {
    systemProperty(
        "lnreader.fixture.cache",
        providers.gradleProperty("lnreader.fixture.cache").orNull
            ?: File(gradle.gradleUserHomeDir, "caches/otaku-test-fixtures/lnreader").absolutePath,
    )
}
