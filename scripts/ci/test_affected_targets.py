#!/usr/bin/env python3
"""Tests for affected_targets.py against the committed ci/module-graph.json.

Run: python3 scripts/ci/test_affected_targets.py
"""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import affected_targets as at  # noqa: E402

GRAPH = at.Graph(json.loads(at.DEFAULT_GRAPH.read_text()))
ANDROID = {"mangaworld", "animeworld", "animeworldtv", "novelworld"}
DESKTOP = {"mangaworld_desktop", "animeworld_desktop", "novelworld_desktop"}
TV_TESTS = ":animeworldtv:testNoFirebaseDebugUnitTest"
IOS = {"mangaworld_ios", "animeworld_ios", "novelworld_ios"}


def run(*files):
    return at.affected(list(files), GRAPH)


class AffectedTargetsTest(unittest.TestCase):
    def test_mangaworld_android_only(self):
        r = run("mangaworld/src/main/java/com/programmersbox/mangaworld/GenericManga.kt")
        self.assertEqual(r.targets, {"mangaworld"})
        self.assertFalse(r.full)

    def test_mangaworld_desktop_only(self):
        r = run("mangaworld/desktop/src/jvmMain/kotlin/Main.kt")
        self.assertEqual(r.targets, {"mangaworld_desktop"})
        self.assertIn(":mangaworld:desktop:jvmTest", r.tests)

    def test_mangaworld_shared_builds_every_mangaworld(self):
        r = run("mangaworld/shared/src/commonMain/kotlin/Reader.kt")
        self.assertEqual(r.targets, {"mangaworld", "mangaworld_desktop", "mangaworld_ios"})

    def test_animeworldtv_only(self):
        r = run("animeworldtv/src/main/java/com/programmersbox/animeworldtv/MainActivity.kt")
        self.assertEqual(r.targets, {"animeworldtv"})
        self.assertFalse(r.full)
        self.assertEqual(at.outputs(r, GRAPH)["ios"], "false")  # no macOS job
        self.assertEqual(run("animeworldtv/proguard-rules.pro").targets, {"animeworldtv"})
        self.assertEqual(run("animeworldtv/src/test/java/HomeTest.kt").targets, set())

    def test_animeworld_shared_builds_the_tv_too(self):
        r = run("animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/link/TvLink.kt")
        self.assertEqual(r.targets, {"animeworld", "animeworldtv"})
        r = run("animeworld/shared/src/commonMain/kotlin/Player.kt")
        self.assertEqual(r.targets, {"animeworld", "animeworldtv", "animeworld_desktop", "animeworld_ios"})

    def test_other_apps_do_not_build_the_tv(self):
        self.assertEqual(run("animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt").targets, {"animeworld"})
        self.assertNotIn("animeworldtv", run("mangaworld/shared/src/commonMain/kotlin/Reader.kt").targets)

    def test_animeworldtv_runs_its_tests(self):
        for path in ["animeworldtv/src/main/java/com/programmersbox/animeworldtv/MainActivity.kt",
                     "animeworldtv/src/test/java/HomeTest.kt"]:
            self.assertIn(TV_TESTS, run(path).tests, path)
        self.assertEqual(run("animeworldtv/src/test/java/HomeTest.kt").targets, set())

    def test_shared_android_code_runs_the_tv_tests(self):
        for path in ["animeworld/shared/src/androidMain/kotlin/TvLink.kt",
                     "animeworld/shared/src/jvmAndroidShared/kotlin/Link.kt",
                     "kmpuiviews/src/androidMain/kotlin/Repo.android.kt"]:
            self.assertIn(TV_TESTS, run(path).tests, path)

    def test_desktop_and_other_apps_do_not_run_the_tv_tests(self):
        for path in ["animeworld/shared/src/jvmMain/kotlin/Player.kt",
                     "mangaworld/shared/src/commonMain/kotlin/Reader.kt",
                     "animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt"]:
            self.assertNotIn(TV_TESTS, run(path).tests, path)

    def test_a_full_build_runs_the_tv_tests(self):
        for path in ["gradle/libs.versions.toml", ".github/workflows/unit_tests.yaml"]:
            tasks = " ".join(run(path).tests).split()
            self.assertEqual(tasks, ["jvmTest", "testAndroidHostTest", TV_TESTS], path)

    def test_kmpuiviews_android_builds_android_apps_only(self):
        r = run("kmpuiviews/src/androidMain/kotlin/Repo.android.kt")
        self.assertEqual(r.targets, ANDROID)
        self.assertTrue(all(not t.endswith(":jvmTest") or t == ":navgraph:jvmTest" for t in r.tests))

    def test_kmpuiviews_common_builds_everything_but_scoped_tests(self):
        r = run("kmpuiviews/src/commonMain/kotlin/Foo.kt")
        self.assertEqual(r.targets, ANDROID | DESKTOP | IOS)
        self.assertFalse(r.full)
        self.assertIn(":kmpuiviews:jvmTest", r.tests)
        self.assertNotIn(":datastore:jvmTest", r.tests)  # datastore doesn't depend on kmpuiviews

    def test_custom_source_sets_use_real_platforms(self):
        self.assertEqual(run("kmpuiviews/src/httpMain/kotlin/Http.kt").targets, DESKTOP)
        self.assertEqual(run("kmpuiviews/src/deviceMain/kotlin/Device.kt").targets, ANDROID | IOS)
        self.assertEqual(run("kmpuiviews/src/usesJvmMain/kotlin/Jvm.kt").targets, ANDROID | DESKTOP)
        self.assertEqual(run("kmpuiviews/src/skikoMain/kotlin/Skiko.kt").targets, DESKTOP | IOS)
        self.assertEqual(run("kmpuiviews/feature/details/src/appleMain/kotlin/Apple.kt").targets, IOS)
        self.assertEqual(run("kmpuiviews/feature/details/src/nativeMain/kotlin/Native.kt").targets, IOS)

    def test_folder_added_to_two_source_sets_uses_their_platforms(self):
        # Not a source set: the build file adds the folder to androidMain and jvmMain.
        for path in ["mangaworld/pagetranslate/src/jvmAndroidMain/kotlin/Page.kt",
                     "mihonsupport/src/jvmAndroidShared/kotlin/Loader.kt"]:
            r = run(path)
            self.assertEqual(r.targets, {"mangaworld", "mangaworld_desktop"}, path)
            self.assertEqual(r.ios_tests, set(), path)
        r = run("mihonsupport/src/jvmAndroidSharedTest/kotlin/LoaderTest.kt")
        self.assertEqual(r.targets, set())
        self.assertEqual(r.tests - {":navgraph:jvmTest"},
                         {":mihonsupport:jvmTest", ":mihonsupport:testAndroidHostTest"})

    def test_android_only_module(self):
        self.assertEqual(run("UIViews/src/main/java/BaseMainActivity.kt").targets, ANDROID)
        self.assertEqual(run("source_utilities/src/main/java/Net.kt").targets, {"mangaworld"})

    def test_anime_extension_runtime(self):
        r = run("source_utilities/aniyomi/src/commonMain/kotlin/Loader.kt")
        self.assertEqual(r.targets, {"animeworld", "animeworldtv", "animeworld_desktop"})  # not on the iOS app's classpath
        self.assertIn(":source_utilities:aniyomi:testAndroidHostTest", r.tests)

    def test_test_only_change_builds_no_apps(self):
        r = run("mihonsupport/src/jvmTest/kotlin/MapperTest.kt")
        self.assertEqual(r.targets, set())
        self.assertIn(":mihonsupport:jvmTest", r.tests)
        self.assertNotIn(":mihonsupport:testAndroidHostTest", r.tests)

    def test_kotlin_change_runs_repo_scanning_test(self):
        self.assertIn(":navgraph:jvmTest", run("UIViews/src/main/java/Screen.kt").tests)
        self.assertNotIn(":navgraph:jvmTest", run("UIViews/src/main/res/values/strings.xml").tests)

    def test_build_logic_is_full(self):
        for path in ["gradle/libs.versions.toml", "buildSrc/src/main/kotlin/AppInfo.kt",
                     "kmpuiviews/build.gradle.kts", "settings.gradle.kts", "scripts/ci/affected_targets.py",
                     "ci/module-graph.json", ".github/workflows/build_check.yaml",
                     ".github/workflows/push_check.yaml"]:
            r = run(path)
            self.assertTrue(r.full, path)
            self.assertEqual(r.targets, ANDROID | DESKTOP | IOS, path)
            self.assertEqual(r.tests, {at.FULL_TEST_TASKS}, path)
            self.assertEqual(r.ios_tests, GRAPH.all_ios_tests(), path)

    def test_workflow_recipe_builds_its_target(self):
        r = run(".github/workflows/novelworld_desktop_build.yaml")
        self.assertEqual(r.targets, {"novelworld_desktop"})
        self.assertEqual(run(".github/workflows/animeworldtv_build.yaml").targets, {"animeworldtv"})
        r = run(".github/workflows/unit_tests.yaml")
        self.assertEqual(r.tests, {at.FULL_TEST_TASKS})
        self.assertEqual(r.ios_tests, set())

    def test_ignored_and_unbuilt_paths_do_nothing(self):
        r = run("README.md", "docs/guide/setup.md", "misc/icon.png", "app/src/main/Foo.kt",
                "renovate.json", "mangaworld/src/androidTest/java/ExampleTest.kt")
        self.assertEqual(r.targets, set())
        self.assertEqual(r.tests - {":navgraph:jvmTest"}, set())
        self.assertEqual(r.ios_tests, set())
        docs = at.outputs(run("docs/x.md", "docs/assets/shot.png", "iosApp/README.md"), GRAPH)
        self.assertEqual({v for k, v in docs.items() if not k.endswith("test_tasks")}, {"false"})
        self.assertEqual(docs["test_tasks"] + docs["ios_test_tasks"], "")

    def test_ios_source_set_builds_only_the_ios_app(self):
        r = run("mangaworld/shared/src/iosMain/kotlin/Reader.ios.kt")
        self.assertEqual(r.targets, {"mangaworld_ios"})
        self.assertIn(":mangaworld:shared:iosSimulatorArm64Test", r.ios_tests)
        self.assertEqual(r.tests, {":navgraph:jvmTest", ":kmpuiviews:shell:jvmTest"})
        self.assertEqual(run("novelworld/ios/src/iosMain/kotlin/Novel.kt").targets, {"novelworld_ios"})
        self.assertEqual(run("kmpuiviews/shell/src/iosMain/kotlin/Shell.kt").targets, IOS)

    def test_other_platforms_start_no_ios_job(self):
        for path in ["kmpuiviews/src/androidMain/kotlin/Repo.android.kt",
                     "kmpuiviews/src/jvmMain/kotlin/Repo.jvm.kt",
                     "kmpuiviews/src/usesJvmMain/kotlin/Jvm.kt",
                     "kmpuiviews/src/jvmTest/kotlin/RepoTest.kt",
                     "UIViews/src/main/java/BaseMainActivity.kt",
                     "sharedutils/src/noFirebase/java/Firebase.kt",
                     "mangaworld/src/main/java/GenericManga.kt",
                     "mangaworld/proguard-rules.pro",
                     "mangaworld/desktop/src/jvmMain/kotlin/Main.kt",
                     # Common code of a module that has no iOS target.
                     "mangaworld/desktop/src/commonMain/composeResources/drawable/icon.xml",
                     ".github/workflows/mangaworld_desktop_build.yaml"]:
            r = run(path)
            self.assertEqual(r.targets & IOS, set(), path)
            self.assertEqual(r.ios_tests, set(), path)
            self.assertEqual(at.outputs(r, GRAPH)["ios"], "false", path)

    def test_designsystem_common_builds_everything_but_scoped_ios_tests(self):
        r = run("kmpuiviews/designsystem/src/commonMain/kotlin/Sheet.kt")
        self.assertEqual(r.targets, ANDROID | DESKTOP | IOS)
        self.assertFalse(r.full)
        self.assertIn(":kmpuiviews:shell:iosSimulatorArm64Test", r.ios_tests)
        self.assertIn(":mangaworld:ios:iosSimulatorArm64Test", r.ios_tests)
        self.assertNotIn(":kmpuiviews:iosSimulatorArm64Test", r.ios_tests)  # core doesn't depend on it
        self.assertNotIn(":datastore:iosSimulatorArm64Test", r.ios_tests)

    def test_ios_test_only_change_builds_no_apps(self):
        r = run("datastore/src/iosTest/kotlin/StoreTest.kt")
        self.assertEqual(r.targets, set())
        self.assertEqual(r.ios_tests, {":datastore:iosSimulatorArm64Test"})
        self.assertEqual(r.tests, {":navgraph:jvmTest"})
        self.assertEqual(at.outputs(r, GRAPH)["ios"], "true")

    def test_common_test_change_runs_on_each_platform(self):
        r = run("telemetry/src/commonTest/kotlin/TelemetryTest.kt")
        self.assertEqual(r.targets, set())
        self.assertIn(":telemetry:jvmTest", r.tests)
        self.assertEqual(r.ios_tests, {":telemetry:iosSimulatorArm64Test"})

    def test_ios_modules_without_tests_are_left_out(self):
        r = run("kmpuiviews/feature/details/src/iosMain/kotlin/Details.kt")
        self.assertEqual(r.targets, IOS)
        self.assertNotIn(":kmpuiviews:feature:details:iosSimulatorArm64Test", r.ios_tests)

    def test_xcode_project_builds_the_ios_apps_only(self):
        for path in ["iosApp/Shared/OtakuApp.swift", "iosApp/OtakuWorld.xcodeproj/project.pbxproj",
                     "scripts/ios/package_ipa.sh", ".github/workflows/ios_build.yaml"]:
            r = run(path)
            self.assertEqual(r.targets, IOS, path)
            self.assertEqual(r.tests, set(), path)
            self.assertEqual(r.ios_tests, set(), path)
            self.assertFalse(r.full, path)

    def test_ios_check_recipe_also_runs_every_ios_test(self):
        for path in [".github/workflows/ios_check.yaml", ".github/workflows/ios_ci.yaml"]:
            r = run(path)
            self.assertEqual(r.targets, IOS, path)
            self.assertEqual(r.ios_tests, GRAPH.all_ios_tests(), path)
            self.assertEqual(r.tests, set(), path)

    def test_release_script_tests_run_only_when_those_files_change(self):
        for path, expected in [("scripts/ios/altstore_source.py", "true"),
                               (".github/workflows/ios_build.yaml", "true"),
                               (".github/workflows/ios_check.yaml", "true"),
                               (".github/scripts/upload-ios-assets.sh", "true"),
                               ("iosApp/Shared/OtakuApp.swift", "false"),
                               ("scripts/ci/affected_targets.py", "false"),
                               ("kmpuiviews/src/commonMain/kotlin/Foo.kt", "false")]:
            self.assertEqual(at.outputs(run(path), GRAPH)["ios_script_tests"], expected, path)

    def test_upload_script_runs_its_tests_without_macos(self):
        r = run(".github/scripts/upload-ios-assets.sh")
        self.assertEqual(r.targets | r.tests | r.ios_tests, set())
        out = at.outputs(r, GRAPH)
        self.assertEqual((out["ios"], out["ios_script_tests"]), ("false", "true"))
        # These need the macOS job, which then runs the script tests too.
        for path in ["scripts/ios/package_ipa.sh", ".github/workflows/ios_build.yaml"]:
            self.assertEqual(at.outputs(run(path), GRAPH)["ios"], "true", path)

    def test_ios_source_runs_the_test_that_scans_it(self):
        # NoTodoInIosMainTest reads every .kt file under a src/iosMain folder.
        r = run("mihonsupport/src/iosMain/kotlin/Loader.ios.kt")
        self.assertIn(":kmpuiviews:shell:jvmTest", r.tests)
        self.assertEqual(r.targets, set())
        self.assertEqual(at.outputs(r, GRAPH)["ios"], "false")
        self.assertNotIn(":kmpuiviews:shell:jvmTest",
                         run("mangaworld/shared/src/iosMain/composeResources/values/strings.xml").tests)

    def test_modules_in_no_ios_app_start_no_ios_job(self):
        in_an_app = {m for t in GRAPH.targets.values() if t["platform"] == "ios" for m in t["modules"]}
        outside = [i["dir"] for p, i in GRAPH.projects.items()
                   if at.IOS_TEST_TASK in i["tests"] and p not in in_an_app]
        self.assertIn("mihonsupport", outside)
        for directory in outside:
            for source_set in ("commonMain", "commonTest", "iosMain", "iosTest"):
                path = f"{directory}/src/{source_set}/kotlin/A.kt"
                own = f":{directory.replace('/', ':')}:{at.IOS_TEST_TASK}"
                self.assertNotIn(own, run(path).ios_tests, path)
        for directory in ("mihonsupport", "source_utilities/aniyomi", "source_utilities/cloudstream"):
            for source_set in ("commonMain", "commonTest", "iosMain", "iosTest"):
                path = f"{directory}/src/{source_set}/kotlin/A.kt"
                self.assertEqual(at.outputs(run(path), GRAPH)["ios"], "false", path)
        self.assertFalse({t for t in GRAPH.all_ios_tests() if t.rsplit(":", 1)[0] not in in_an_app})

    def test_proguard_rules_are_android_only(self):
        r = run("favoritesdatabase/proguard-rules.pro")
        self.assertEqual(r.targets, ANDROID)
        self.assertEqual(r.ios_tests, set())
        self.assertIn(":animeworld:shared:testAndroidHostTest", r.tests)
        self.assertNotIn(":favoritesdatabase:jvmTest", r.tests)
        self.assertEqual(run("mangaworld/proguard-rules.pro").targets, {"mangaworld"})
        # A module without Android keeps the platforms it has.
        self.assertEqual(run("mangaworld/desktop/rules.pro").targets, {"mangaworld_desktop"})

    def test_gitignore_affects_nothing(self):
        r = run(".gitignore", "kmpuiviews/.gitignore", "mangaworld/.gitignore", "mangaworld/desktop/.gitignore")
        self.assertEqual(r.targets | r.tests | r.ios_tests, set())

    def test_example_script_affects_the_ios_app_that_copies_it(self):
        r = run("sharedutils/jsextensionloader/src/androidMain/res/raw/example_novel.js")
        self.assertEqual(r.targets, ANDROID | {"novelworld_ios"})
        self.assertEqual(r.ios_tests, {":sharedutils:jsextensionloader:iosSimulatorArm64Test",
                                       ":kmpuiviews:shell:iosSimulatorArm64Test"})

    def test_new_or_removed_ios_module_is_full(self):
        # Both change the module's build file and settings.gradle.kts.
        r = run("newworld/ios/build.gradle.kts", "newworld/ios/src/iosMain/kotlin/New.kt")
        self.assertTrue(r.full)
        self.assertEqual(r.targets, ANDROID | DESKTOP | IOS)

    def test_outputs_format(self):
        out = at.outputs(run("novelworld/src/main/java/Novel.kt"), GRAPH)
        self.assertEqual(out["novelworld"], "true")
        self.assertEqual(out["mangaworld"], "false")
        self.assertEqual(out["ios"], "false")
        self.assertEqual(out["full"], "false")
        self.assertEqual(out["run_tests"], "true")

    def test_outputs_keep_ios_tests_apart(self):
        out = at.outputs(run("kmpuiviews/src/commonMain/kotlin/Foo.kt"), GRAPH)
        self.assertEqual(out["mangaworld_ios"], "true")
        self.assertEqual(out["ios"], "true")
        self.assertNotIn("iosSimulatorArm64Test", out["test_tasks"])
        self.assertIn(":kmpuiviews:iosSimulatorArm64Test", out["ios_test_tasks"].split())
        full = at.outputs(run("settings.gradle.kts"), GRAPH)
        self.assertEqual(full["ios_test_tasks"].split(), sorted(GRAPH.all_ios_tests()))

    def test_changed_files_lists_moved_deleted_and_non_ascii_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            def git(*args):
                subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.com", *args],
                               cwd=tmp, check=True, capture_output=True)
            old = Path(tmp, "kmpuiviews/src/iosMain/kotlin/A.kt")
            new = Path(tmp, "kmpuiviews/src/androidMain/kotlin/A.kt")
            gone = Path(tmp, "novelworld/ios/src/iosMain/kotlin/B.kt")
            accented = Path(tmp, "datastore/src/iosTest/kotlin/Caf\u00e9 \u6f2b.kt")
            for path in (old, gone):
                path.parent.mkdir(parents=True)
                path.write_text(f"class {path.stem}\n" * 20)
            new.parent.mkdir(parents=True)
            git("init", "-q")
            git("add", ".")
            git("commit", "-qm", "one")
            old.rename(new)
            gone.unlink()
            accented.parent.mkdir(parents=True)
            accented.write_text("class C")
            git("add", "-A")
            git("commit", "-qm", "two")
            with mock.patch.object(at, "REPO_ROOT", Path(tmp)):
                files = at.changed_files("HEAD~1", "HEAD")
            self.assertEqual(set(files), {str(p.relative_to(tmp)) for p in (old, new, gone, accented)})

    def test_workflows_use_every_output(self):
        """Each app has a job that starts from the script's output of the same name."""
        folder = at.REPO_ROOT / ".github/workflows"
        for name in ["build_check.yaml", "push_check.yaml"]:
            outputs, jobs = (folder / name).read_text().split("\n  mangaworld:\n", 1)
            for key in [*(ANDROID | DESKTOP), "test_tasks", "run_tests"]:
                self.assertIn(f"{key}: ${{{{ steps.affected.outputs.{key} }}}}", outputs, name)
                self.assertIn(f"needs.changes.outputs.{key}", jobs, name)
        workflow = (folder / "ios_ci.yaml").read_text()
        for key in [*IOS, "ios", "ios_test_tasks", "ios_script_tests"]:
            self.assertIn(f"${{{{ steps.affected.outputs.{key} }}}}", workflow)
        for key in ["apps", "apps_json", "ios", "ios_test_tasks", "ios_script_tests"]:
            self.assertIn(f"needs.changes.outputs.{key}", workflow)

    def test_nothing_waits_for_ios(self):
        """iOS is slow, so the other builds and the releases must not depend on it."""
        folder = at.REPO_ROOT / ".github/workflows"
        for name in ["build_check.yaml", "push_check.yaml"]:
            self.assertNotIn("/ios_", (folder / name).read_text(), name)
        for name in ["nightly_release.yaml", "main_release.yml"]:
            before, release = (folder / name).read_text().split("\n  release:\n", 1)
            self.assertNotIn("/ios_", before, name)
            needs = next(line for line in release.splitlines() if line.startswith("    needs:"))
            self.assertNotIn("ios", needs.lower(), name)

    def test_bad_ref_fails_open(self):
        import contextlib
        import io
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            at.main(["--base", "does-not-exist-ref"])
        self.assertIn("full=true", buf.getvalue())
        self.assertIn("ios=true", buf.getvalue())


if __name__ == "__main__":
    unittest.main()
