import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.KonanTarget
import java.io.File

/*
 * Writes ci/module-graph.json, which scripts/ci/affected_targets.py reads to decide which CI
 * targets a PR can affect. For every module it records which platform each source set compiles
 * for, and which modules sit on the runtime classpath of each app target and each unit-test task.
 *
 * Run it with CI=true so the graph matches what CI configures (settings.gradle.kts and some
 * build files leave modules and KSP processors out on CI), and with the iOS targets, which are
 * opt-in. Nothing here is compiled for iOS, so Linux writes the same graph as macOS:
 *
 *   CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph           rewrite ci/module-graph.json
 *   CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph --check   fail if it is out of date
 */
private const val CI_GRAPH_COMMAND = "CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph"

/** App targets CI builds: output key -> (project path, platform). */
private val ciTargets = mapOf(
    "mangaworld" to (":mangaworld" to "android"),
    "animeworld" to (":animeworld" to "android"),
    "animeworldtv" to (":animeworldtv" to "android"),
    "novelworld" to (":novelworld" to "android"),
    "mangaworld_desktop" to (":mangaworld:desktop" to "desktop"),
    "animeworld_desktop" to (":animeworld:desktop" to "desktop"),
    "novelworld_desktop" to (":novelworld:desktop" to "desktop"),
    "mangaworld_ios" to (":mangaworld:ios" to "ios"),
    "animeworld_ios" to (":animeworld:ios" to "ios"),
    "novelworld_ios" to (":novelworld:ios" to "ios"),
)

/** Runtime classpath CI builds for Android apps (the noFirebase release APK). */
private const val ANDROID_APP_CLASSPATH = "noFirebaseReleaseRuntimeClasspath"

/** The one Android app whose own unit tests CI runs. It names that task after its flavor and build type. */
private const val TV_APP = ":animeworldtv"
private const val TV_TEST_TASK = "testNoFirebaseDebugUnitTest"
private const val TV_TEST_CLASSPATH = "noFirebaseDebugUnitTestRuntimeClasspath"

/** Test tasks the unit_tests and ios_check workflows run, with the platform each one exercises. */
private val ciTestTasks = mapOf(
    "jvmTest" to "desktop",
    "testAndroidHostTest" to "android",
    TV_TEST_TASK to "android",
    "iosSimulatorArm64Test" to "ios",
)

fun Project.registerCiModuleGraph() {
    check(this == rootProject) { "registerCiModuleGraph must be called on the root project" }
    val root = this
    val parts = subprojects.map { sub ->
        sub.tasks.register("ciModuleGraphPart", CiModuleGraphPartTask::class.java) {
            projectPath.set(sub.path)
            projectDir.set(sub.projectDir.relativeTo(root.projectDir).invariantSeparatorsPath)
            kind.set(sub.provider { sub.ciKind() })
            sourceSets.set(sub.provider { sub.ciSourceSets() })
            processors.set(sub.provider { sub.ciProcessors() })
            val target = ciTargets.values.firstOrNull { it.first == sub.path }
            if (target != null) {
                appClasspath.set(sub.ciClasspath(sub.provider { sub.ciAppConfiguration(target.second) }))
            }
            jvmTestClasspath.set(
                sub.ciClasspath(sub.provider { sub.ciTestConfiguration("jvmTest", KotlinPlatformType.jvm) })
            )
            androidHostTestClasspath.set(
                sub.ciClasspath(
                    sub.provider { sub.ciTestConfiguration("testAndroidHostTest", KotlinPlatformType.androidJvm) }
                )
            )
            if (sub.path == TV_APP) {
                tvTestClasspath.set(sub.ciClasspath(sub.provider { TV_TEST_CLASSPATH }))
            }
            iosTestClasspath.set(sub.ciClasspath(sub.provider { sub.ciIosConfiguration("test") }))
            output.set(sub.layout.buildDirectory.file("ci/module-graph-part.json"))
        }
    }
    tasks.register("ciModuleGraph", CiModuleGraphTask::class.java) {
        group = "verification"
        description = "Writes ci/module-graph.json for scoped PR builds (--check to verify it)."
        partFiles.from(parts.map { p -> p.flatMap { it.output } })
        targets.set(ciTargets.mapValues { "${it.value.first}|${it.value.second}" })
        ciEnvironment.set(providers.environmentVariable("CI").orElse(""))
        includeIos.set(AppInfo.includeIos(root))
        graphFile.set(root.layout.projectDirectory.file("ci/module-graph.json"))
    }
}

private fun Project.ciKind(): String = when {
    extensions.findByType(KotlinMultiplatformExtension::class.java) != null -> "kmp"
    plugins.hasPlugin("com.android.base") -> "android"
    else -> "other"
}

private fun KotlinTarget.ciPlatform(): String? = when {
    platformType == KotlinPlatformType.androidJvm -> "android"
    platformType == KotlinPlatformType.jvm -> "desktop"
    this is KotlinNativeTarget && konanTarget.family == Family.IOS -> "ios"
    else -> null // not built in CI
}

/**
 * Source set name -> "main|android,desktop" or "test|desktop". Only KMP modules have entries. A
 * folder under src/ that a build file adds to source sets of another name, such as
 * src/jvmAndroidShared, has an entry too.
 */
private fun Project.ciSourceSets(): Map<String, String> {
    val kotlin = extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return emptyMap()
    val main = sortedMapOf<String, MutableSet<String>>()
    val test = sortedMapOf<String, MutableSet<String>>()
    kotlin.targets.forEach { target ->
        val platform = target.ciPlatform()
        target.compilations.forEach { compilation ->
            val bucket = if (compilation.name == "main") main else test
            compilation.allKotlinSourceSets.forEach { ss ->
                (ss.kotlin.srcDirs.mapNotNull { it.ciSourceFolder(projectDir) } + ss.name).forEach { name ->
                    val platforms = bucket.getOrPut(name) { sortedSetOf() }
                    if (platform != null) platforms += platform
                }
            }
        }
    }
    val result = sortedMapOf<String, String>()
    test.forEach { (name, platforms) -> result[name] = "test|" + platforms.joinToString(",") }
    // A source set in any main compilation ships in the app, so "main" wins.
    main.forEach { (name, platforms) -> result[name] = "main|" + platforms.joinToString(",") }
    return result
}

/** The folder under src/ that holds this source folder, or null when it is somewhere else, such as build/. */
private fun File.ciSourceFolder(projectDir: File): String? =
    relativeToOrNull(projectDir)?.invariantSeparatorsPath?.split("/")
        ?.takeIf { it.size > 2 && it[0] == "src" }?.get(1)

/** KSP processor project -> platforms whose generated code it feeds in this module ("android,desktop"). */
private fun Project.ciProcessors(): Map<String, String> {
    val result = sortedMapOf<String, MutableSet<String>>()
    configurations.filter { it.name.startsWith("ksp") }.forEach { config ->
        val platforms = when {
            config.name == "ksp" -> listOf("android") // plain Android module
            config.name.startsWith("kspJvm") -> listOf("desktop")
            config.name.startsWith("kspAndroid") -> listOf("android")
            config.name.startsWith("kspIos") -> listOf("ios")
            config.name.startsWith("kspCommonMain") -> listOf("android", "desktop", "ios")
            else -> emptyList()
        }
        config.dependencies.withType(ProjectDependency::class.java).forEach { dep ->
            result.getOrPut(dep.path) { sortedSetOf() } += platforms
        }
    }
    return result.filterValues { it.isNotEmpty() }.mapValues { it.value.joinToString(",") }.toSortedMap()
}

private fun Project.ciAppConfiguration(platform: String): String? = when (platform) {
    "android" -> ANDROID_APP_CLASSPATH
    "ios" -> ciIosConfiguration("main")
    else -> extensions.findByType(KotlinMultiplatformExtension::class.java)
        ?.targets?.firstOrNull { it.platformType == KotlinPlatformType.jvm }
        ?.compilations?.findByName("main")?.runtimeDependencyConfigurationName
}

/**
 * Runtime classpath for a CI test task, or null when the module has no such task. Uses the
 * target's test compilation when it exposes one, else its main compilation (a superset for
 * everything except test-only project dependencies).
 */
private fun Project.ciTestConfiguration(taskName: String, platformType: KotlinPlatformType): String? {
    if (taskName !in tasks.names) return null
    // Plain JVM modules (e.g. :navgraph) alias jvmTest to test.
    if (extensions.findByType(KotlinMultiplatformExtension::class.java) == null) {
        return "testRuntimeClasspath".takeIf { platformType == KotlinPlatformType.jvm && configurations.findByName(it) != null }
    }
    val target = extensions.findByType(KotlinMultiplatformExtension::class.java)
        ?.targets?.firstOrNull { it.platformType == platformType } ?: return null
    val compilations = target.compilations
    return compilations
        .firstOrNull {
            it.name != "main" && it.name.contains("test", ignoreCase = true) && !it.name.contains("device", ignoreCase = true)
        }
        ?.runtimeDependencyConfigurationName
        ?.takeIf { configurations.findByName(it) != null }
        ?: compilations.findByName("main")?.runtimeDependencyConfigurationName
}

/**
 * What an iOS compilation links, or null when the module has no iOS target. Native compilations have
 * no runtime classpath: the libraries they compile against include transitive ones, and the linker
 * takes the same list. The simulator and device targets have the same project dependencies.
 */
private fun Project.ciIosConfiguration(compilation: String): String? =
    extensions.findByType(KotlinMultiplatformExtension::class.java)
        ?.targets?.withType(KotlinNativeTarget::class.java)
        ?.firstOrNull { it.konanTarget == KonanTarget.IOS_SIMULATOR_ARM64 }
        ?.compilations?.findByName(compilation)?.compileDependencyConfigurationName

private fun Project.ciClasspath(configurationName: Provider<String>): Provider<ResolvedComponentResult> =
    configurationName.flatMap { name ->
        configurations.named(name).flatMap { it.incoming.resolutionResult.rootComponent }
    }

private fun ResolvedComponentResult.projectPaths(): List<String> {
    val seen = mutableSetOf<ResolvedComponentResult>()
    val queue = ArrayDeque(listOf(this))
    val paths = sortedSetOf<String>()
    while (queue.isNotEmpty()) {
        val component = queue.removeFirst()
        if (!seen.add(component)) continue
        (component.id as? ProjectComponentIdentifier)?.let { paths += it.projectPath }
        component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue += it.selected }
    }
    return paths.toList()
}

abstract class CiModuleGraphPartTask : DefaultTask() {
    @get:Input abstract val projectPath: Property<String>
    @get:Input abstract val projectDir: Property<String>
    @get:Input abstract val kind: Property<String>
    @get:Input abstract val sourceSets: MapProperty<String, String>
    @get:Input abstract val processors: MapProperty<String, String>
    @get:Input @get:Optional abstract val appClasspath: Property<ResolvedComponentResult>
    @get:Input @get:Optional abstract val jvmTestClasspath: Property<ResolvedComponentResult>
    @get:Input @get:Optional abstract val androidHostTestClasspath: Property<ResolvedComponentResult>
    @get:Input @get:Optional abstract val tvTestClasspath: Property<ResolvedComponentResult>
    @get:Input @get:Optional abstract val iosTestClasspath: Property<ResolvedComponentResult>
    @get:OutputFile abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        val tests = sortedMapOf<String, Any>()
        jvmTestClasspath.orNull?.let {
            tests["jvmTest"] = mapOf("platform" to ciTestTasks.getValue("jvmTest"), "modules" to it.projectPaths())
        }
        androidHostTestClasspath.orNull?.let {
            tests["testAndroidHostTest"] = mapOf(
                "platform" to ciTestTasks.getValue("testAndroidHostTest"),
                "modules" to it.projectPaths(),
            )
        }
        tvTestClasspath.orNull?.let {
            tests[TV_TEST_TASK] = mapOf("platform" to ciTestTasks.getValue(TV_TEST_TASK), "modules" to it.projectPaths())
        }
        iosTestClasspath.orNull?.let {
            tests["iosSimulatorArm64Test"] = mapOf(
                "platform" to ciTestTasks.getValue("iosSimulatorArm64Test"),
                "modules" to it.projectPaths(),
            )
        }
        val json = mapOf(
            "path" to projectPath.get(),
            "dir" to projectDir.get(),
            "kind" to kind.get(),
            "sourceSets" to sourceSets.get().toSortedMap().mapValues { (_, v) ->
                val (role, platforms) = v.split("|")
                mapOf("role" to role, "platforms" to platforms.split(",").filter { it.isNotEmpty() })
            },
            "processors" to processors.get().toSortedMap().mapValues { it.value.split(",") },
            "tests" to tests,
            "appModules" to appClasspath.orNull?.projectPaths(),
        )
        output.get().asFile.writeText(JsonOutput.toJson(json))
    }
}

abstract class CiModuleGraphTask : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val partFiles: ConfigurableFileCollection
    @get:Input abstract val targets: MapProperty<String, String>
    @get:Input abstract val ciEnvironment: Property<String>
    @get:Input abstract val includeIos: Property<Boolean>
    @get:Internal abstract val graphFile: RegularFileProperty

    @get:Input
    @set:Option(option = "check", description = "Fail if ci/module-graph.json is out of date instead of writing it.")
    var checkOnly: Boolean = false

    init {
        outputs.upToDateWhen { false }
    }

    @Suppress("UNCHECKED_CAST")
    @TaskAction
    fun run() {
        if (ciEnvironment.get().isEmpty()) {
            throw GradleException("Run with CI=true so the graph matches CI: $CI_GRAPH_COMMAND")
        }
        if (!includeIos.get()) {
            throw GradleException("Run with -Potaku.includeIos=true so the graph has the iOS apps: $CI_GRAPH_COMMAND")
        }
        val slurper = JsonSlurper()
        val parts = partFiles.files
            .map { slurper.parse(it) as Map<String, Any?> }
            .associateBy { it["path"] as String }
            .toSortedMap()
        val targetJson = targets.get().toSortedMap().mapValues { (_, value) ->
            val (path, platform) = value.split("|")
            val modules = parts[path]?.get("appModules") as? List<String>
                ?: throw GradleException("No classpath resolved for CI target $path")
            mapOf("project" to path, "platform" to platform, "modules" to modules)
        }
        val projectJson = parts.mapValues { (_, part) -> part - "path" - "appModules" }
        val text = JsonOutput.prettyPrint(
            JsonOutput.toJson(
                mapOf(
                    "_comment" to "Generated by ./gradlew ciModuleGraph. Read by scripts/ci/affected_targets.py. Do not edit.",
                    "targets" to targetJson,
                    "projects" to projectJson,
                )
            )
        ) + "\n"
        val file = graphFile.get().asFile
        if (checkOnly) {
            if (!file.exists() || file.readText() != text) {
                throw GradleException("ci/module-graph.json is out of date. Run $CI_GRAPH_COMMAND and commit the result.")
            }
            logger.lifecycle("ci/module-graph.json is up to date.")
        } else {
            file.parentFile.mkdirs()
            file.writeText(text)
            logger.lifecycle("Wrote ${file.path}")
        }
    }
}
