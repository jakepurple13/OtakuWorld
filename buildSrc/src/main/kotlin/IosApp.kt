import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

/**
 * Shared setup for the `*world/ios` apps, the counterpart of [otakuDesktopApp]. Call it after the
 * `plugins {}` block. settings.gradle.kts includes these modules only with `-Potaku.includeIos=true`.
 *
 * [framework] is the static framework that iosApp/OtakuWorld.xcodeproj links. The project expects
 * the app target's name followed by "Kit".
 */
fun Project.otakuIosApp(framework: String, bundleId: String) {
    extensions.configure<KotlinMultiplatformExtension> {
        listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                baseName = framework
                isStatic = true
                binaryOption("bundleId", bundleId)
            }
        }
    }

    // See MultiplatformLibraryPlugin: picks the simulator that tests run on.
    providers.gradleProperty("otaku.iosSimulatorDevice").orNull?.let { name ->
        tasks.withType<KotlinNativeSimulatorTest>().configureEach { device.set(name) }
    }
}
