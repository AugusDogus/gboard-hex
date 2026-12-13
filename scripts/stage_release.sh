#!/usr/bin/env bash
# Run from a clean checkout of the public project. Only these four files leave the builder.
set -euo pipefail
cd "$(dirname "$0")/.."
tag=${1:?expected release tag}
output=${2:?expected signed APK directory}
git diff --quiet HEAD -- || { echo "Checkout has uncommitted edits" >&2; exit 1; }
mkdir -p build/stage
cp "$output/gboard-hex.apk" "$output/gboard-hex-spell-relay.apk" build/stage/
cp build/updater/gboard-hex-updater.apk build/stage/
cp patches/build/libs/gboard-hex-voice-0.1.0.mpp build/stage/gboard-hex-voice.mpp
scripts/verify_release.sh "$tag" build/stage

# Use a temporary index so release binaries never enter main or the source tag.
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export GIT_INDEX_FILE="$work/index"
git read-tree HEAD
for name in gboard-hex.apk gboard-hex-spell-relay.apk gboard-hex-updater.apk gboard-hex-voice.mpp; do
  blob=$(git hash-object -w "build/stage/$name")
  git update-index --add --cacheinfo "100644,$blob,release/$name"
done
commit=$(git commit-tree "$(git write-tree)" -p HEAD -m "Stage signed packages for $tag")
git push origin "$commit:refs/heads/publish/$tag"
