#!/usr/bin/env bash
# Usage: upload-ios-assets.sh <tag> <artifacts-dir> [<previous-altstore.json>]
# Uploads the IPAs one at a time (3 tries each). With a third argument it then builds altstore.json
# from the IPAs that were uploaded, and uploads that last. main_release.yml passes one for every v*
# tag, and nightlies don't. A tag that isn't vX.Y.Z has no IPAs, but it can become the latest release,
# so it carries the previous entries forward. The previous file may be missing. Always exits 0: iOS problems must not block the Android release.
# Needs `gh`, python3, GH_TOKEN and GH_REPO.
set -uo pipefail

tag="${1:?tag required}"
dir="${2:?artifacts dir required}"
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir "$work/uploaded"

upload() {
  local f="$1" i
  for i in 1 2 3; do
    gh release upload "$tag" "$f" --clobber && return 0
    echo "upload of $f failed (try $i/3)" >&2
    sleep "${UPLOAD_RETRY_SLEEP:-5}"
  done
  echo "::warning::could not upload $(basename "$f") after 3 tries"
  return 1
}

while IFS= read -r f; do
  if upload "$f"; then cp "$f" "$work/uploaded/"; fi
done < <(find "$dir" -type f -name '*.ipa' | sort)

if [ $# -ge 3 ]; then
  if ! python3 "$here/../../scripts/ios/altstore_source.py" --repo "${GH_REPO:?}" --tag "$tag" \
    --assets "$work/uploaded" --previous "$3" --out "$work/altstore.json"; then
    echo "::warning::could not build altstore.json"
  elif [ -f "$work/altstore.json" ]; then
    upload "$work/altstore.json"
  fi
fi
exit 0
