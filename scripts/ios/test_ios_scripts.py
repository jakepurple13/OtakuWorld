#!/usr/bin/env python3
"""Tests for the iOS release scripts. Run: python3 scripts/ios/test_ios_scripts.py"""
import json
import os
import plistlib
import stat
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
REPO = "someone/SomeRepo"
TAG = "v34.1.0"
KEYS = ("mangaworld", "animeworld", "novelworld")
NAMES = {"mangaworld": "MangaWorld", "animeworld": "AnimeWorld", "novelworld": "NovelWorld"}


def make_ipa(folder, key, version="34.1.0", file_version=None, build="1570000", extra=None):
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / f"{key}-ios-{file_version or version}.ipa"
    info = {
        "CFBundleIdentifier": f"com.programmersbox.{key}",
        "CFBundleShortVersionString": version,
        "CFBundleVersion": build,
        "MinimumOSVersion": "17.0",
        **(extra or {}),
    }
    app = f"Payload/{NAMES[key]}.app"
    with zipfile.ZipFile(path, "w") as ipa:
        ipa.writestr(f"{app}/Info.plist", plistlib.dumps(info, fmt=plistlib.FMT_BINARY))
        # A bundle inside the app has an Info.plist too, and it must not be read instead.
        ipa.writestr(f"{app}/Frameworks/Kit.framework/Info.plist",
                     plistlib.dumps({"CFBundleIdentifier": "wrong"}))
    return path


def previous_entry(key, tag="v34.0.0"):
    return {
        "name": NAMES[key],
        "bundleIdentifier": f"com.programmersbox.{key}",
        "versions": [{
            "version": "34.0.0",
            "downloadURL": f"https://github.com/{REPO}/releases/download/{tag}/{key}-ios-34.0.0.ipa",
        }],
    }


def write_program(path, text):
    path.write_text(text)
    path.chmod(path.stat().st_mode | stat.S_IXUSR)


class TempCase(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.tmp = Path(temp.name)
        self.assets = self.tmp / "assets"
        self.assets.mkdir()
        self.previous = self.tmp / "previous.json"


class AltStoreSourceTest(TempCase):
    def run_script(self, tag=TAG, expect=0):
        out = self.tmp / "altstore.json"
        result = subprocess.run(
            [sys.executable, str(HERE / "altstore_source.py"), "--repo", REPO, "--tag", tag,
             "--assets", str(self.assets), "--previous", str(self.previous), "--out", str(out)],
            capture_output=True, text=True)
        self.assertEqual(expect, result.returncode, result.stderr)
        self.log = result.stdout + result.stderr
        return json.loads(out.read_text()) if out.exists() else None

    def test_all_three_apps_in_order(self):
        for key in KEYS:
            make_ipa(self.assets, key)
        source = self.run_script()
        self.assertEqual(["MangaWorld", "AnimeWorld", "NovelWorld"], [a["name"] for a in source["apps"]])
        for app in source["apps"]:
            for field in ("name", "bundleIdentifier", "developerName", "localizedDescription", "iconURL"):
                self.assertTrue(app[field], field)
            self.assertEqual({"entitlements": [], "privacy": {}}, app["appPermissions"])
        self.assertNotIn("::warning::", self.log)

    def test_values_come_from_the_ipa(self):
        ipa = make_ipa(self.assets, "mangaworld", version="35.2.1", build="777")
        version = self.run_script()["apps"][0]["versions"][0]
        self.assertEqual("35.2.1", version["version"])
        self.assertEqual("777", version["buildVersion"])
        self.assertEqual(ipa.stat().st_size, version["size"])
        self.assertEqual("17.0", version["minOSVersion"])
        self.assertRegex(version["date"], r"^\d{4}-\d\d-\d\d$")

    def test_urls_use_the_repo_and_tag(self):
        make_ipa(self.assets, "animeworld")
        app = self.run_script()["apps"][0]
        self.assertEqual(f"https://github.com/{REPO}/releases/download/{TAG}/animeworld-ios-34.1.0.ipa",
                         app["versions"][0]["downloadURL"])
        prefix = f"https://raw.githubusercontent.com/{REPO}/{TAG}/"
        self.assertTrue(app["iconURL"].startswith(prefix))
        self.assertTrue((ROOT / app["iconURL"][len(prefix):]).is_file(), app["iconURL"])

    def test_privacy_keys_come_from_the_ipa(self):
        make_ipa(self.assets, "novelworld",
                 extra={"NSCameraUsageDescription": "Scans codes.", "UIFileSharingEnabled": True})
        self.assertEqual({"NSCameraUsageDescription": "Scans codes."},
                         self.run_script()["apps"][0]["appPermissions"]["privacy"])

    def test_missing_app_keeps_its_previous_entry(self):
        make_ipa(self.assets, "mangaworld")
        make_ipa(self.assets, "novelworld")
        self.previous.write_text(json.dumps({"apps": [previous_entry(k) for k in KEYS]}))
        apps = self.run_script()["apps"]
        self.assertEqual(3, len(apps))
        self.assertEqual(previous_entry("animeworld"), apps[1])
        self.assertEqual("34.1.0", apps[0]["versions"][0]["version"])

    def test_missing_app_without_a_previous_entry_is_left_out_with_a_warning(self):
        make_ipa(self.assets, "mangaworld")
        self.assertEqual(["MangaWorld"], [a["name"] for a in self.run_script()["apps"]])
        self.assertIn("::warning::AnimeWorld", self.log)
        self.assertIn("::warning::NovelWorld", self.log)

    def test_malformed_previous_file_counts_as_absent(self):
        make_ipa(self.assets, "mangaworld")
        bad_entries = {"apps": ["text", None, {"bundleIdentifier": []},
                                {**previous_entry("animeworld"), "versions": []},
                                {**previous_entry("novelworld"), "versions": [{"downloadURL": 3}]}]}
        for text in ("", "<html>", "[]", "null", '{"apps": 5}', json.dumps(bad_entries)):
            with self.subTest(text):
                self.previous.write_text(text)
                self.assertEqual(["MangaWorld"], [a["name"] for a in self.run_script()["apps"]])
                self.assertIn("::warning::AnimeWorld", self.log)

    def test_only_an_unreadable_previous_file_is_warned_about(self):
        # The first release with a store file has no previous one, and that is not a problem.
        make_ipa(self.assets, "mangaworld")
        self.run_script()
        self.assertNotIn("::warning::The previous", self.log)
        for content in (b"<html>", b"[]", b'{"apps": 5}', b"\xff\xfe"):
            with self.subTest(content):
                self.previous.write_bytes(content)
                self.run_script()
                self.assertIn("::warning::The previous", self.log)

    def test_previous_entry_of_the_same_tag_is_not_trusted(self):
        # A rerun reads the file of its own release, whose IPA may be the one that failed to upload.
        make_ipa(self.assets, "mangaworld")
        self.previous.write_text(json.dumps({"apps": [previous_entry("animeworld", tag=TAG)]}))
        self.assertEqual(["MangaWorld"], [a["name"] for a in self.run_script()["apps"]])
        self.assertIn("::warning::AnimeWorld", self.log)

    def test_no_ipas_carries_every_entry_forward(self):
        self.previous.write_text(json.dumps({"apps": [previous_entry(k) for k in KEYS]}))
        self.assertEqual([previous_entry(k) for k in ("mangaworld", "animeworld", "novelworld")],
                         self.run_script()["apps"])

    def test_nothing_to_list_writes_no_file(self):
        self.assertIsNone(self.run_script())

    def test_unknown_or_duplicate_ipa_is_an_error(self):
        make_ipa(self.assets, "mangaworld", extra={"CFBundleIdentifier": "com.example.other"})
        self.run_script(expect=1)
        make_ipa(self.assets, "mangaworld")
        make_ipa(self.assets, "mangaworld", file_version="34.1.1")
        self.run_script(expect=1)


FAKE_GH = """#!/bin/sh
# Called as: gh release upload <tag> <file> --clobber
name=$(basename "$4")
echo "$3 $name" >> "$UPLOAD_LOG"
case " $FAIL " in *" $name "*) exit 1 ;; esac
cp "$4" "$RELEASE/"
"""


class UploadTest(TempCase):
    def upload(self, fail="", stable=True):
        fake_bin = self.tmp / "bin"
        release = self.tmp / "release"
        for folder in (fake_bin, release):
            folder.mkdir(exist_ok=True)
        write_program(fake_bin / "gh", FAKE_GH)
        log = self.tmp / "uploads.log"
        log.write_text("")
        command = ["bash", str(ROOT / ".github/scripts/upload-ios-assets.sh"), TAG, str(self.assets)]
        if stable:
            command.append(str(self.previous))
        result = subprocess.run(command, capture_output=True, text=True, env={
            **os.environ, "PATH": f"{fake_bin}:{os.environ['PATH']}", "GH_REPO": REPO, "FAIL": fail,
            "UPLOAD_LOG": str(log), "RELEASE": str(release), "UPLOAD_RETRY_SLEEP": "0"})
        self.assertEqual(0, result.returncode, result.stderr)
        self.log = result.stdout + result.stderr
        source = release / "altstore.json"
        self.source = json.loads(source.read_text()) if source.exists() else None
        return [line.split()[1] for line in log.read_text().splitlines()]

    def make_all(self):
        for key in KEYS:
            make_ipa(self.assets / f"ios-ipa-{key}", key)

    def test_store_file_goes_last(self):
        self.make_all()
        uploads = self.upload()
        self.assertEqual(4, len(uploads))
        self.assertEqual("altstore.json", uploads[-1])
        self.assertEqual(3, len(self.source["apps"]))

    def test_nightly_uploads_no_store_file(self):
        self.make_all()
        self.assertEqual(3, len(self.upload(stable=False)))

    def test_failed_upload_is_retried_and_not_listed(self):
        self.make_all()
        self.previous.write_text(json.dumps({"apps": [previous_entry("animeworld")]}))
        uploads = self.upload(fail="animeworld-ios-34.1.0.ipa novelworld-ios-34.1.0.ipa")
        self.assertEqual(3, uploads.count("animeworld-ios-34.1.0.ipa"))
        self.assertEqual(["MangaWorld", "AnimeWorld"], [a["name"] for a in self.source["apps"]])
        self.assertEqual("34.0.0", self.source["apps"][1]["versions"][0]["version"])
        self.assertIn("::warning::NovelWorld", self.log)

    def test_no_ipas_and_no_previous_file_uploads_nothing(self):
        self.assertEqual([], self.upload())

    def test_missing_artifacts_folder_still_carries_the_store_file_forward(self):
        self.assets.rmdir()
        self.previous.write_text(json.dumps({"apps": [previous_entry("mangaworld")]}))
        self.assertEqual(["altstore.json"], self.upload())


FAKE_XCODEBUILD = r"""#!/bin/bash
# Makes a small app where the real one would put its archive.
while [ $# -gt 0 ]; do
  case "$1" in
    -scheme) scheme="$2"; shift ;;
    -archivePath) archive="$2"; shift ;;
    OTAKU_VERSION=*) version="${1#*=}" ;;
    OTAKU_FULL_VERSION=*) full_version="${1#*=}" ;;
    OTAKU_BUILD=*) build="${1#*=}" ;;
    CODE_SIGNING_ALLOWED=NO) unsigned=1 ;;
  esac
  shift
done
[ -n "$unsigned" ] || exit 65
app="$archive/Products/Applications/$scheme.app"
mkdir -p "$app/Frameworks/Kit.framework"
printf 'binary' > "$app/$scheme"; chmod 755 "$app/$scheme"
printf 'binary' > "$app/Frameworks/Kit.framework/Kit"
ln -s Kit "$app/Frameworks/Kit.framework/Link"
touch "$app/.DS_Store"
id="com.programmersbox.$(echo "$scheme" | tr '[:upper:]' '[:lower:]')"
plutil -create xml1 "$app/Info.plist"
plutil -insert CFBundleIdentifier -string "${FAKE_ID:-$id}" "$app/Info.plist"
plutil -insert CFBundleExecutable -string "$scheme" "$app/Info.plist"
plutil -insert CFBundleShortVersionString -string "${FAKE_VERSION:-$version}" "$app/Info.plist"
plutil -insert OtakuFullVersion -string "${FAKE_FULL_VERSION:-$full_version}" "$app/Info.plist"
plutil -insert CFBundleVersion -string "${FAKE_BUILD:-$build}" "$app/Info.plist"
plutil -insert MinimumOSVersion -string "${FAKE_MIN_OS:-17.0}" "$app/Info.plist"
plutil -create xml1 "$app/Frameworks/Kit.framework/Info.plist"
plutil -insert CFBundleExecutable -string Kit "$app/Frameworks/Kit.framework/Info.plist"
if [ -n "$FAKE_EXTRA" ]; then mkdir -p "$app/$(dirname "$FAKE_EXTRA")"; touch "$app/$FAKE_EXTRA"; fi
"""


@unittest.skipUnless(sys.platform == "darwin", "packaging needs plutil")
class PackageTest(TempCase):
    def package(self, app="mangaworld", version="34.1.0", expect_ok=True, **env):
        fake_bin = self.tmp / "bin"
        fake_bin.mkdir(exist_ok=True)
        write_program(fake_bin / "xcodebuild", FAKE_XCODEBUILD)
        write_program(fake_bin / "lipo", '#!/bin/sh\necho "${FAKE_ARCHS:-arm64}"\n')
        write_program(fake_bin / "codesign",
                      '#!/bin/sh\necho "${FAKE_SIGNATURE:-code object is not signed at all}" >&2\n')
        base = {k: v for k, v in os.environ.items() if k not in ("CI", "OTAKU_VERSION_CODE")}
        out = self.tmp / "out"
        result = subprocess.run(["bash", str(HERE / "package_ipa.sh"), app, version, str(out)],
                                capture_output=True, text=True,
                                env={**base, "PATH": f"{fake_bin}:{base['PATH']}", **env})
        self.assertEqual(expect_ok, result.returncode == 0, result.stdout + result.stderr)
        ipas = sorted(out.glob("*")) if out.exists() else []
        if not expect_ok:
            self.assertEqual([], ipas, "a rejected IPA must not be left behind")
            return result.stderr
        self.assertEqual([f"{app}-ios-{version}.ipa"], [p.name for p in ipas])
        return ipas[0]

    def info(self, ipa):
        with zipfile.ZipFile(ipa) as archive:
            return plistlib.loads(archive.read("Payload/MangaWorld.app/Info.plist"))

    def test_nightly_version_keeps_its_suffix_only_where_about_reads_it(self):
        info = self.info(self.package(version="34.1.0-alpha.20261230.0000", OTAKU_VERSION_CODE="1570000"))
        self.assertEqual("34.1.0", info["CFBundleShortVersionString"])
        self.assertEqual("34.1.0-alpha.20261230.0000", info["OtakuFullVersion"])
        self.assertEqual("1570000", info["CFBundleVersion"])

    def test_layout_keeps_links_and_modes_without_mac_files(self):
        with zipfile.ZipFile(self.package()) as archive:
            names = archive.namelist()
            self.assertEqual({"Payload"}, {name.split("/")[0] for name in names})
            self.assertFalse([n for n in names if ".DS_Store" in n or "__MACOSX" in n])
            link = archive.getinfo("Payload/MangaWorld.app/Frameworks/Kit.framework/Link")
            self.assertTrue(stat.S_ISLNK(link.external_attr >> 16))
            binary = archive.getinfo("Payload/MangaWorld.app/MangaWorld")
            self.assertTrue((binary.external_attr >> 16) & stat.S_IXUSR)

    def test_mismatches_are_rejected(self):
        for env, message in (
                ({"FAKE_ID": "com.programmersbox.mangaworld.debug"}, "bundle ID"),
                ({"FAKE_VERSION": "1.0"}, "version"),
                ({"FAKE_FULL_VERSION": "34.1.0-alpha.1"}, "full version"),
                ({"FAKE_BUILD": "3"}, "build number"),
                ({"FAKE_MIN_OS": "18.0"}, "minimum iOS"),
                ({"FAKE_ARCHS": "x86_64 arm64"}, "architecture"),
                ({"FAKE_SIGNATURE": "TeamIdentifier=ABCDE12345"}, "signed"),
                ({"FAKE_EXTRA": "js_extensions/example_manga.js"}, "example"),
                ({"FAKE_EXTRA": "embedded.mobileprovision"}, "provisioning")):
            with self.subTest(message):
                self.assertIn(message, self.package(expect_ok=False, **env))

    def test_bad_arguments_are_rejected(self):
        self.package(app="otherworld", expect_ok=False)
        for version in ("34.1", "v34.1.0", "34.1.0/../x", "34.1.0;id", "34.1.0\n1"):
            with self.subTest(version):
                self.package(version=version, expect_ok=False)

    def test_ci_must_set_the_build_number(self):
        self.package(expect_ok=False, CI="true")


if __name__ == "__main__":
    unittest.main()
