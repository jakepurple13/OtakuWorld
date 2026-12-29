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
                implementation(commonLibs.ktorCore)
                implementation(commonLibs.okio)
                implementation(projects.kmpmodels)
                implementation(projects.sharedutils.jsextensionloader)
            }
        }

        commonTest {
            dependencies {
                implementation(commonLibs.kotlin.test)
                implementation(commonLibs.coroutinesTest)
                implementation(commonLibs.ktorMock)
            }
        }

        androidMain {
            kotlin.srcDir("src/jvmAndroidShared/kotlin")
            resources.srcDir("src/jvmAndroidShared/resources")
            dependencies {
                implementation(commonLibs.zipline)
                implementation(androidLibs.okhttpLib)
                implementation(commonLibs.ktorOkHttp)
                implementation(projects.datastore)
                implementation(projects.sharedutils.kmpextensionloader)
                implementation(project.dependencies.platform(commonLibs.koin.bom))
                implementation(commonLibs.koinCores)
            }
        }

        jvmMain {
            kotlin.srcDir("src/jvmAndroidShared/kotlin")
            resources.srcDir("src/jvmAndroidShared/resources")
            dependencies {
                implementation(commonLibs.zipline)
                implementation(androidLibs.okhttpLib)
                implementation(commonLibs.ktorOkHttp)
                implementation(projects.datastore)
                implementation(projects.sharedutils.kmpextensionloader)
                implementation(project.dependencies.platform(commonLibs.koin.bom))
                implementation(commonLibs.koinCores)
                implementation(desktopLibs.kotlin.multiplatform.appdirs)
            }
        }

        getByName("androidHostTest") {
            kotlin.srcDir("src/jvmAndroidSharedTest/kotlin")
            dependencies {
                implementation(commonLibs.kotlin.test)
                implementation(commonLibs.ktorMock)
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
    // LnPluginScanTest only runs when this is set.
    providers.gradleProperty("lnreader.scan").orNull?.let {
        systemProperty("lnreader.scan", it)
        // It reads from the network, so an earlier result says nothing.
        outputs.upToDateWhen { false }
        outputs.cacheIf { false }
    }
}
