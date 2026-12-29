#!/usr/bin/env bash
# Usage: package_ipa.sh <mangaworld|animeworld|novelworld> <version> <out-dir>
# Builds a release of one app for devices with signing off, and writes
# <out-dir>/<app>-ios-<version>.ipa. AltStore and SideStore sign it when they install it.
# The build number is OTAKU_VERSION_CODE, which CI must set. Needs macOS with Xcode.
set -euo pipefail

fail() { echo "error: $*" >&2; exit 1; }

[ $# -eq 3 ] || fail "usage: $0 <mangaworld|animeworld|novelworld> <version> <out-dir>"
app="$1"
version="$2"
case "$app" in
  mangaworld) scheme=MangaWorld ;;
  animeworld) scheme=AnimeWorld ;;
  novelworld) scheme=NovelWorld ;;
  *) fail "unknown app: $app" ;;
esac
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || fail "bad version: $version"
if [ -n "${CI:-}" ] && [ -z "${OTAKU_VERSION_CODE:-}" ]; then
  fail "OTAKU_VERSION_CODE is not set, and a release needs a build number that grows."
fi
build="${OTAKU_VERSION_CODE:-2}" # The same local default as AppInfo.kt.
# iOS takes only numbers in a version. A nightly's suffix is in the file name and in the version that About shows.
short_version="${version%%-*}"

root="$(cd "$(dirname "$0")/../.." && pwd)"
mkdir -p "$3"
out="$(cd "$3" && pwd)/$app-ios-$version.ipa"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

xcodebuild archive \
  -project "$root/iosApp/OtakuWorld.xcodeproj" \
  -scheme "$scheme" \
  -configuration Release \
  -destination 'generic/platform=iOS' \
  -archivePath "$work/app.xcarchive" \
  -derivedDataPath "$work/DerivedData" \
  CODE_SIGNING_ALLOWED=NO \
  OTAKU_VERSION="$short_version" \
  OTAKU_FULL_VERSION="$version" \
  OTAKU_BUILD="$build"

mkdir "$work/ipa"
cp -Rp "$work/app.xcarchive/Products/Applications" "$work/ipa/Payload"
# -y keeps symbolic links, and -X leaves out Mac file attributes.
(cd "$work/ipa" && zip -qryX "$work/app.ipa" Payload -x '*.DS_Store' -x '*__MACOSX*')

# Check what users will download, not the folder it was made from.
mkdir "$work/check"
unzip -q "$work/app.ipa" -d "$work/check"
bundle="$work/check/Payload/$scheme.app"
[ "$(ls "$work/check/Payload")" = "$scheme.app" ] || fail "Payload must hold only $scheme.app"

plist() { plutil -extract "$2" raw -o - "$1/Info.plist"; }
expect() { [ "$2" = "$3" ] || fail "$1 is '$3', expected '$2'"; }
expect "bundle ID" "com.programmersbox.$app" "$(plist "$bundle" CFBundleIdentifier)"
expect "version" "$short_version" "$(plist "$bundle" CFBundleShortVersionString)"
expect "full version" "$version" "$(plist "$bundle" OtakuFullVersion)"
expect "build number" "$build" "$(plist "$bundle" CFBundleVersion)"
expect "minimum iOS" "17.0" "$(plist "$bundle" MinimumOSVersion)"

examples="$(find "$bundle" -name 'example_*.js')"
[ -z "$examples" ] || fail "an example extension is inside: $examples"
profiles="$(find "$bundle" -name '*.mobileprovision')"
[ -z "$profiles" ] || fail "a provisioning profile is inside: $profiles"

for part in "$bundle" "$bundle"/Frameworks/*.framework; do
  [ -d "$part" ] || continue
  binary="$part/$(plist "$part" CFBundleExecutable)"
  name="${binary#"$work/check/Payload/"}"
  expect "architecture of $name" "arm64" "$(lipo -archs "$binary")"
  # The linker may add an ad-hoc signature, which names no team. A real one must not ship.
  signature="$(codesign -dvv "$binary" 2>&1 || true)"
  case "$signature" in
    *"not signed at all"*) echo "$name: no signature" ;;
    *"Signature=adhoc"*) echo "$name: ad-hoc signature only" ;;
    *) fail "$name is signed: $signature" ;;
  esac
done

mv "$work/app.ipa" "$out"
echo "$out: $short_version ($build), $(wc -c < "$out" | tr -d ' ') bytes"
