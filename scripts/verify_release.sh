#!/usr/bin/env bash
# Print the release header only after checking every public APK.
set -euo pipefail
tag=${1:?expected release tag}
cd "${2:?expected output directory}"
cert=46c171233e95e62bf403076e09766707b8b14a573fce7f8d66b61de0fce10ddb
verify_apk() {
  local apk=$1 pkg=$2 badging
  apksigner verify --print-certs "$apk" | grep 'certificate SHA-256 digest:' | \
    diff - <(echo "Signer #1 certificate SHA-256 digest: $cert") >&2 || return 1
  badging=$(aapt dump badging "$apk")
  [[ "$badging" == "package: name='$pkg' "* ]] || return 1
  printf '%s\n' "${badging%%$'\n'*}"
}
verify_apk gboard-hex-spell-relay.apk local.gboardhex.spellrelay >/dev/null
keyboard=$(verify_apk gboard-hex.apk com.google.android.inputmethod.latin.hexengine)
manifest=$(aapt dump xmltree gboard-hex.apk AndroidManifest.xml)
for entry in android.permission.REQUEST_INSTALL_PACKAGES android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION \
             local.gboardhex.updater.SettingsActivity local.gboardhex.updater.UpdateJob local.gboardhex.updater.InstallResult; do
  grep -Fq "$entry" <<< "$manifest" || { echo "Missing $entry in the keyboard" >&2; exit 1; }
done
pattern="versionCode='([0-9]+)' versionName='([0-9.]+-release-arm64-v8a)'"
[[ "$keyboard" =~ $pattern ]] || { echo "Expected stable ARM64 Gboard" >&2; exit 1; }
code=${BASH_REMATCH[1]}
version=${BASH_REMATCH[2]}
[[ "$tag" == "gboard-$code" || "$tag" =~ ^hex-$code-[0-9a-f]{12}$ ]] || exit 1
unzip -tq gboard-hex-voice.mpp >/dev/null
echo "$version ($code)"
