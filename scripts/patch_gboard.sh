#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "Usage: $0 INPUT.xapk OUTPUT_DIR" >&2
  exit 2
fi

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
input=$(realpath "$1")
output=$(realpath -m "$2")
mkdir -p "$output"
cd "$root"

./prepare-deps.sh
./gradlew :extension:testReleases :patches:build --no-daemon

java -jar deps/morphe-desktop-2.5.0-all.jar patch \
  -p deps/patches-2.5.0.mpp -e "Clone app" \
  -O packageName=com.google.android.inputmethod.latin.hexengine \
  -p patches/build/libs/gboard-hex-voice-0.1.0.mpp -e "Hex engine" -e "Keyboard updates" -e "Spell-check suggestions in strip" -e "Stock Gboard flags" -e "Skip signature self-check" \
  --exclusive --validate \
  -r "$output/patch-result.json" \
  -o "$output/gboard-hex.apk" \
  "$input" 2>&1 | tee "$output/patch.log"

build_tool=$(find "${ANDROID_HOME:?ANDROID_HOME is required}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
"$build_tool/apksigner" verify --verbose --print-certs "$output/gboard-hex.apk" | tee "$output/signature.log"
# Installed copies only accept updates signed with the same key; refuse to ship anything else.
expected_cert=${EXPECTED_CERT_SHA256:-}
if [[ -n "$expected_cert" ]] && ! grep -q "certificate SHA-256 digest: $expected_cert" "$output/signature.log"; then
  echo "gboard-hex.apk isn't signed with the expected key ($expected_cert); installed copies would reject it." \
    "Restore deps/morphe-data/morphe.keystore and patch again." >&2
  exit 1
fi
"$build_tool/aapt" dump badging "$output/gboard-hex.apk" > "$output/badging.txt"
grep -q "package: name='com.google.android.inputmethod.latin.hexengine'" "$output/badging.txt"
"$root/scripts/build_relay.sh" "$output"
(
  cd "$output"
  sha256sum gboard-hex.apk gboard-hex-spell-relay.apk > SHA256SUMS
)
