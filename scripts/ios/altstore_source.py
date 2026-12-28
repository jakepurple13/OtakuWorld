#!/usr/bin/env python3
"""Writes the source file that AltStore and SideStore users add to install the iOS apps.

Every file in --assets must already be on the release --tag, because its link goes in the source. An
app without an IPA there keeps its entry from --previous, the source of the release before. If there
is nothing to list, no file is written. Python 3.9 or newer, standard library only.

Format: https://faq.altstore.io/developers/make-a-source
"""
import argparse
import datetime
import json
import plistlib
import re
import sys
import zipfile
from pathlib import Path
from urllib.parse import quote

APPS = {
    "com.programmersbox.mangaworld": (
        "MangaWorld", "Read manga with a list or page-by-page reader."),
    "com.programmersbox.animeworld": (
        "AnimeWorld", "Watch anime from the sources you choose."),
    "com.programmersbox.novelworld": (
        "NovelWorld", "Read web and light novels."),
}
NO_SOURCES = "The app comes with no sources. You add them as JavaScript extensions."
INFO_PLIST = re.compile(r"Payload/[^/]+\.app/Info\.plist")


def warn(message):
    print(f"::warning::{message}")


def read_info(ipa):
    with zipfile.ZipFile(ipa) as archive:
        names = [name for name in archive.namelist() if INFO_PLIST.fullmatch(name)]
        if len(names) != 1:
            sys.exit(f"error: {ipa.name} must hold one app, but it holds {len(names)}")
        return plistlib.loads(archive.read(names[0]))


def read_ipas(folder):
    ipas = {}
    for ipa in sorted(folder.glob("*.ipa")):
        info = read_info(ipa)
        bundle_id = info["CFBundleIdentifier"]
        if bundle_id not in APPS:
            sys.exit(f"error: {ipa.name} has an unknown bundle ID: {bundle_id}")
        if bundle_id in ipas:
            sys.exit(f"error: {ipa.name} and {ipas[bundle_id][0].name} are the same app")
        ipas[bundle_id] = (ipa, info)
    return ipas


def make_entry(bundle_id, ipa, info, repo, tag):
    name, description = APPS[bundle_id]
    icon = f"iosApp/{name}/Assets.xcassets/AppIcon.appiconset/AppIcon.png"
    return {
        "name": name,
        "bundleIdentifier": bundle_id,
        "developerName": repo.split("/")[0],
        "localizedDescription": f"{description} {NO_SOURCES}",
        "iconURL": f"https://raw.githubusercontent.com/{repo}/{quote(tag)}/{icon}",
        "versions": [{
            "version": info["CFBundleShortVersionString"],
            "buildVersion": info["CFBundleVersion"],
            "date": datetime.datetime.now(datetime.timezone.utc).date().isoformat(),
            "downloadURL": download_url(repo, tag, ipa.name),
            "size": ipa.stat().st_size,
            "minOSVersion": info["MinimumOSVersion"],
        }],
        # AltStore refuses an app whose permissions differ from these. An unsigned app has no
        # entitlements.
        "appPermissions": {
            "entitlements": [],
            "privacy": {k: v for k, v in info.items() if k.endswith("UsageDescription")},
        },
    }


def download_url(repo, tag, file_name):
    return f"https://github.com/{repo}/releases/download/{quote(tag)}/{quote(file_name)}"


def read_previous(path, repo, tag):
    """The usable entries of the previous source by bundle ID. A bad file counts as an empty one."""
    try:
        apps = json.loads(path.read_text(encoding="utf-8"))["apps"]
        entries = {app["bundleIdentifier"]: app for app in apps if is_entry(app)}
    except FileNotFoundError:
        print("There is no previous store source.")
        return {}
    except (OSError, ValueError, KeyError, TypeError) as error:
        warn(f"The previous store source can't be read, so it is ignored: {error!r}")
        return {}
    # On a rerun the previous source can be this release's own, and an upload that failed since then
    # may have removed the file it names.
    this_release = download_url(repo, tag, "")
    return {bundle_id: app for bundle_id, app in entries.items()
            if not app["versions"][0]["downloadURL"].startswith(this_release)}


def is_entry(app):
    try:
        return app["bundleIdentifier"] in APPS and isinstance(app["versions"][0]["downloadURL"], str)
    except (KeyError, IndexError, TypeError):
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--repo", required=True, help="owner/name on GitHub")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--assets", required=True, type=Path, help="folder of uploaded IPAs")
    parser.add_argument("--previous", required=True, type=Path, help="may be missing")
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()

    ipas = read_ipas(args.assets)
    previous = read_previous(args.previous, args.repo, args.tag)
    apps = []
    for bundle_id, (name, _) in APPS.items():
        if bundle_id in ipas:
            apps.append(make_entry(bundle_id, *ipas[bundle_id], args.repo, args.tag))
        elif bundle_id in previous:
            print(f"{name} has no new IPA, so its previous entry stays.")
            apps.append(previous[bundle_id])
        else:
            warn(f"{name} has no new IPA and no usable previous entry, so it is not in the store "
                 "source. Users of the store lose it until the next release that has it.")
    if not apps:
        warn("No app can be listed, so there is no store source for this release.")
        return
    source = {
        "name": "OtakuWorld",
        "website": f"https://github.com/{args.repo}",
        "apps": apps,
        "news": [],
    }
    args.out.write_text(json.dumps(source, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
