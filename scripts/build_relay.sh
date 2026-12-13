#!/usr/bin/env bash
# Build the spell-check relay APK, signed with Morphe's keystore like the patched Gboard: the two share a
# signature-level permission, so they must share a key.
#
# Usage: scripts/build_relay.sh OUTPUT_DIR
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 OUTPUT_DIR" >&2
  exit 2
fi

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
output=$(realpath -m "$1")
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
build_tool=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
android_jar="$sdk/platforms/android-36/android.jar"
keystore="$root/deps/morphe-data/morphe.keystore"
[[ -f "$keystore" ]] || { echo "No $keystore; patch Gboard once first so Morphe creates it." >&2; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$output" "$work/classes"

"$build_tool/aapt2" compile --dir "$root/relay/res" -o "$work/res.zip"
"$build_tool/aapt2" link -I "$android_jar" --manifest "$root/relay/AndroidManifest.xml" \
  --min-sdk-version 31 --target-sdk-version 36 -o "$work/unsigned.apk" "$work/res.zip"
find "$root/relay/src" -name '*.java' -print0 |
  xargs -0 javac -source 11 -target 11 -Xlint:-options -encoding UTF-8 -cp "$android_jar" -d "$work/classes"
find "$work/classes" -name '*.class' -print0 |
  xargs -0 "$build_tool/d8" --release --min-api 31 --lib "$android_jar" --output "$work"
(cd "$work" && zip -q unsigned.apk classes.dex)
"$build_tool/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"
# Morphe's documented default keystore credentials (the same ones Morphe signs the patched Gboard with).
"$build_tool/apksigner" sign --ks "$keystore" --ks-key-alias Morphe --ks-pass pass:Morphe --key-pass pass:Morphe \
  --out "$output/gboard-hex-spell-relay.apk" "$work/aligned.apk"
"$build_tool/apksigner" verify "$output/gboard-hex-spell-relay.apk"
echo "Built $output/gboard-hex-spell-relay.apk"
