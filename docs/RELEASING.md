# Releasing OtakuWorld

How to cut a stable release (`vX.Y.Z`) of MangaWorld, AnimeWorld, and NovelWorld for Android,
Desktop, and iOS, and of AnimeWorld TV.

## Overview

| Piece                                      | Where                                   | What it does                                                                                     |
|--------------------------------------------|-----------------------------------------|--------------------------------------------------------------------------------------------------|
| `otakuVersionName`                         | `buildSrc/src/main/kotlin/AppInfo.kt`   | App version name. The version code comes from `GITHUB_RUN_NUMBER + 5000` on CI.                  |
| `CHANGELOG.md`                             | repo root                               | Release notes, one `## [X.Y.Z] - YYYY-MM-DD` section per release.                                |
| `vX.Y.Z` tag                               | `develop`                               | Pushing it triggers `.github/workflows/main_release.yml`.                                        |
| `main_release.yml`                         | `.github/workflows/`                    | Builds the Android APKs, Desktop installers and iOS IPAs, then creates the GitHub release.      |
| `ios_build.yaml`                           | `.github/workflows/`                    | Builds one app's unsigned IPA. Called by the release workflows.                                  |
| `altstore.json`                            | GitHub release asset                    | The source AltStore and SideStore users add. Built by `scripts/ios/altstore_source.py`.          |
| `update.json`                              | `master` branch                         | Drives the in-app update prompt on Android. Only `update_real_version` is used for the check. AnimeWorld TV also reads `update_url` and its file names (`animetv_file`, `animetv_no_firebase_file`): if one is wrong, the TV never offers the update. |

The Desktop apps update themselves from the per-app update `.yml` files that the release workflow
uploads to the GitHub release. They need no manual step.

## Steps

### 1. Prepare the release on `develop`

1. Decide which merged PRs are in the release. Anything merged after the tag commit goes into the
   next release.
2. Set `otakuVersionName` in `buildSrc/src/main/kotlin/AppInfo.kt` to `X.Y.Z`. Set `OTAKU_VERSION` in
   `iosApp/Config/Base.xcconfig` to the same.
3. In `CHANGELOG.md`, rename `[Unreleased]` to `[X.Y.Z] - YYYY-MM-DD`. Set the compare link to
   `vPREVIOUS...vX.Y.Z`. Check that every PR in the release is listed, and that no excluded PR is.
4. Open a PR with these changes (for example `chore(release): X.Y.Z`) and merge it into `develop`.

### 2. Tag and build

1. Pull `develop` and check that `HEAD` is the commit you want to release.
2. Create and push the tag. The tag must match `vX.Y.Z` exactly. Other tag names skip the Desktop
   builds (`.github/scripts/desktop-version.sh stable`).

   ```bash
   git checkout develop
   git pull
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```

3. Watch the **Release Workflow** run:

   ```bash
   gh run list --workflow main_release.yml --limit 1
   gh run watch <run-id>
   ```

   The Android jobs (`mangaworld`, `animeworld`, `novelworld`) must succeed or no release is
   created. Desktop jobs are `continue-on-error`, so a failed Desktop leg does not block the
   release. Check them anyway.

   The `animeworldtv` job doesn't block the release either. If it fails, the release has no TV app, and
   TVs aren't offered the update. If its summary says that only `noFirebase` was built, the secret
   `ANIME_SERVICES_TWO` is empty or has no client for `com.programmersbox.animeworldtv`.

   The release job also waits for the three iOS jobs. They can take up to about an hour, plus the
   time they spend queued for a macOS runner. A failed iOS build does not block the release. To
   retry one, re-run that job from the run page. GitHub then re-runs the release job after it,
   which uploads the IPA and rebuilds `altstore.json`.

4. If a job fails for a flaky reason, rerun only the failed jobs:

   ```bash
   gh run rerun <run-id> --failed
   ```

### 3. Check the GitHub release

Open `https://github.com/jakepurple13/OtakuWorld/releases/tag/vX.Y.Z` and check that it has:

- The APKs for each app (`*-release.apk`, `*-no-firebase-release.apk`, and the no-cloud variants),
  including `animeworldtv-release.apk` and `animeworldtv-no-firebase-release.apk`.
- Desktop installers for each app: ZIP/DMG (macOS arm64 and x64), NSIS `.exe` (Windows), AppImage
  and `.deb` (Linux).
- The per-app Desktop update `.yml` files.
- `<app>-ios-X.Y.Z.ipa` for each app. They are unsigned.
- `altstore.json`. It is uploaded after the IPAs, so it only names files that exist.
  `https://github.com/jakepurple13/OtakuWorld/releases/latest/download/altstore.json` serves it
  from the latest release.

An app whose iOS build or upload failed keeps its entry from the previous `altstore.json`, which
points at the older IPA. If there is no previous entry, the app is left out of the file. Look for
warnings in the `Upload iOS assets` step.

Paste the `CHANGELOG.md` section for `X.Y.Z` into the release body if it is empty.

### 4. Turn on the in-app update prompt

`update.json` lives on `master`, not `develop`. Do this only after the release has its APKs. The
prompt sends users to `update_url`, so it must not point at a missing release.

1. Check out `master` and edit `update.json`:

   ```json
   "update_real_version": "X.Y.Z",
   "update_url": "https://github.com/jakepurple13/OtakuWorld/releases/download/vX.Y.Z/",
   ```

2. Commit (`Update update.json to vX.Y.Z`) and push to `master`.
3. Check the live file:

   ```bash
   curl -s https://raw.githubusercontent.com/jakepurple13/OtakuWorld/master/update.json
   ```

### 5. After the release

1. On `develop`, add a new `## [Unreleased]` section to the top of `CHANGELOG.md` with
   `vX.Y.Z` as the compare base.
2. Watch Crashlytics for new issues in `X.Y.Z` over the next few days.

## Checklist

Copy this into the release PR or an issue.

```markdown
### Release vX.Y.Z

**Prepare (`develop`)**
- [ ] Decide which PRs are in the release (and which go to the next one)
- [ ] `otakuVersionName` in `buildSrc/src/main/kotlin/AppInfo.kt` set to `X.Y.Z`
- [ ] `OTAKU_VERSION` in `iosApp/Config/Base.xcconfig` set to `X.Y.Z`
- [ ] `CHANGELOG.md`: `[Unreleased]` renamed to `[X.Y.Z] - YYYY-MM-DD`, compare link updated
- [ ] Every included PR is in the changelog; no excluded PR is
- [ ] Release PR merged into `develop`
- [ ] CI green on `develop`

**Tag and build**
- [ ] `develop` pulled; `HEAD` is the release commit
- [ ] Tag `vX.Y.Z` created and pushed
- [ ] Release Workflow: `mangaworld`, `animeworld`, `novelworld` jobs passed
- [ ] Release Workflow: `animeworldtv` job passed (or failure understood)
- [ ] Release Workflow: Desktop jobs passed (or failures understood)
- [ ] Release Workflow: iOS jobs passed (or failures understood)
- [ ] `Release APK` job passed

**GitHub release**
- [ ] APKs attached for all three apps (full, no-firebase, no-cloud)
- [ ] APKs attached for AnimeWorld TV (full, no-firebase)
- [ ] `mapping.txt` of AnimeWorld TV saved from the run's `Anime Tv Mapping` artifact, which GitHub deletes after a while
- [ ] Desktop installers attached for all three apps (macOS, Windows, Linux)
- [ ] Desktop update `.yml` files attached
- [ ] IPAs attached for all three apps, and `altstore.json` (or the failures understood)
- [ ] Release notes filled in from `CHANGELOG.md`

**In-app update (`master`)**
- [ ] `update.json`: `update_real_version` = `X.Y.Z`
- [ ] `update.json`: `update_url` points at `.../releases/download/vX.Y.Z/`
- [ ] `update.json`: `animetv_file` and `animetv_no_firebase_file` match the TV's files in the release
- [ ] Pushed to `master`
- [ ] `curl` of the raw `update.json` shows the new version

**After**
- [ ] New `[Unreleased]` section added to `CHANGELOG.md` on `develop`
- [ ] Crashlytics checked for new issues in `X.Y.Z`
```
