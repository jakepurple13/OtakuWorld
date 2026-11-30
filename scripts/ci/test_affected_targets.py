#!/usr/bin/env python3
"""Tests for affected_targets.py against the committed ci/module-graph.json.

Run: python3 scripts/ci/test_affected_targets.py
"""

import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import affected_targets as at  # noqa: E402

GRAPH = at.Graph(json.loads(at.DEFAULT_GRAPH.read_text()))
ANDROID = {"mangaworld", "animeworld", "novelworld"}
DESKTOP = {"mangaworld_desktop", "animeworld_desktop", "novelworld_desktop"}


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

    def test_mangaworld_shared_builds_both(self):
        r = run("mangaworld/shared/src/commonMain/kotlin/Reader.kt")
        self.assertEqual(r.targets, {"mangaworld", "mangaworld_desktop"})

    def test_kmpuiviews_android_builds_android_apps_only(self):
        r = run("kmpuiviews/src/androidMain/kotlin/Repo.android.kt")
        self.assertEqual(r.targets, ANDROID)
        self.assertTrue(all(not t.endswith(":jvmTest") or t == ":navgraph:jvmTest" for t in r.tests))

    def test_kmpuiviews_common_builds_everything_but_scoped_tests(self):
        r = run("kmpuiviews/src/commonMain/kotlin/Foo.kt")
        self.assertEqual(r.targets, ANDROID | DESKTOP)
        self.assertFalse(r.full)
        self.assertIn(":kmpuiviews:jvmTest", r.tests)
        self.assertNotIn(":datastore:jvmTest", r.tests)  # datastore doesn't depend on kmpuiviews

    def test_custom_source_sets_use_real_platforms(self):
        self.assertEqual(run("kmpuiviews/src/httpMain/kotlin/Http.kt").targets, DESKTOP)
        self.assertEqual(run("kmpuiviews/src/deviceMain/kotlin/Device.kt").targets, ANDROID)
        self.assertEqual(run("kmpuiviews/src/usesJvmMain/kotlin/Jvm.kt").targets, ANDROID | DESKTOP)

    def test_android_only_module(self):
        self.assertEqual(run("UIViews/src/main/java/BaseMainActivity.kt").targets, ANDROID)
        self.assertEqual(run("source_utilities/src/main/java/Net.kt").targets, {"mangaworld"})

    def test_anime_extension_runtime(self):
        r = run("source_utilities/aniyomi/src/commonMain/kotlin/Loader.kt")
        self.assertEqual(r.targets, {"animeworld", "animeworld_desktop"})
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
                     "ci/module-graph.json", ".github/workflows/build_check.yaml"]:
            r = run(path)
            self.assertTrue(r.full, path)
            self.assertEqual(r.targets, ANDROID | DESKTOP, path)
            self.assertEqual(r.tests, {at.FULL_TEST_TASKS}, path)

    def test_workflow_recipe_builds_its_target(self):
        r = run(".github/workflows/novelworld_desktop_build.yaml")
        self.assertEqual(r.targets, {"novelworld_desktop"})
        self.assertEqual(run(".github/workflows/unit_tests.yaml").tests, {at.FULL_TEST_TASKS})

    def test_ignored_and_unbuilt_paths_do_nothing(self):
        r = run("README.md", "docs/guide/setup.md", "misc/icon.png", "animeworldtv/src/main/Foo.kt",
                "renovate.json", "mangaworld/src/androidTest/java/ExampleTest.kt")
        self.assertEqual(r.targets, set())
        self.assertEqual(r.tests - {":navgraph:jvmTest"}, set())

    def test_outputs_format(self):
        out = at.outputs(run("novelworld/src/main/java/Novel.kt"), GRAPH)
        self.assertEqual(out["novelworld"], "true")
        self.assertEqual(out["mangaworld"], "false")
        self.assertEqual(out["full"], "false")
        self.assertEqual(out["run_tests"], "true")

    def test_bad_ref_fails_open(self):
        import contextlib
        import io
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            at.main(["--base", "does-not-exist-ref"])
        self.assertIn("full=true", buf.getvalue())


if __name__ == "__main__":
    unittest.main()
