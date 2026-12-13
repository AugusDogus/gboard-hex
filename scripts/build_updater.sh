#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
tools="$sdk/build-tools/36.0.0"
android="$sdk/platforms/android-36/android.jar"
output="$PWD/build/updater"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/generated" "$work/classes" "$output"
"$tools/aapt2" compile --dir updater/res -o "$work/resources.zip"
"$tools/aapt2" link -I "$android" --manifest updater/AndroidManifest.xml \
  --java "$work/generated" --min-sdk-version 34 --target-sdk-version 36 -o "$work/app.apk" "$work/resources.zip"
javac --release 11 -d "$work/test" updater/src/local/gboardhex/updater/Release.java updater/test/ReleaseTest.java
java -ea -cp "$work/test" local.gboardhex.updater.ReleaseTest
javac --release 11 -cp "$android" -d "$work/classes" "$work/generated/local/gboardhex/updater/R.java" updater/src/local/gboardhex/updater/*.java
find "$work/classes" -name '*.class' -print0 |
  xargs -0 "$tools/d8" --release --min-api 34 --lib "$android" --output "$work"
(cd "$work" && zip -q app.apk classes.dex)
"$tools/zipalign" -f 4 "$work/app.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks deps/morphe-data/morphe.keystore --ks-key-alias Morphe \
  --ks-pass pass:Morphe --key-pass pass:Morphe --out "$output/gboard-hex-updater.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$output/gboard-hex-updater.apk"
