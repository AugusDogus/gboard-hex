# Building Gboard Hex

Use JDK 21, Android SDK Platform 36 and Build Tools 36.0.0. Set `ANDROID_HOME` and put the JDK on your path. You need an ARM64 Gboard XAPK from your own Play installation for the full build.

```sh
./prepare-deps.sh
./gradlew :patches:build
scripts/patch_gboard.sh /path/to/gboard.xapk build/local
(cd build/local && sha256sum --check SHA256SUMS)
```

The Gradle target builds `patches/build/libs/gboard-hex-voice-0.1.0.mpp`. Load it under **Sources → Add → Local** in Morphe Manager, or use the script above to select the same patches as the downloadable keyboard. Use **Hex engine** by itself for dictation. The alternate **Hex voice typing** patch switches keyboards or opens a sheet.

Morphe creates a signing key on the first local build. Keep it private and back it up. The built-in updater accepts only project-signed keyboards, so update personal builds with the same local key.

## How the mic works

The patch locates the speech recognizer factory, listener and result builder from stable strings and calls in the current Gboard build. It installs a proxy for the speech engine and uses Android’s speech recognizer API to call Hex. An additional binding lets Hex use the foreground keyboard’s microphone capability during dictation.

Gboard draws the mic ring from Hex’s audio levels. While Hex listens, the proxy sends empty updates to keep the session open. The finished transcript arrives as one result. If a required fingerprint changes, the patch build stops.

## Releases

Public builds use reviewed boolean and numeric flags from a generic Android emulator. They contain no imported keyboard preferences. Run `python3 scripts/stock_flags.py generate` after editing the snapshot. Keep local device dumps and generated overrides out of commits.

The build service stages a signed keyboard APK and a Morphe bundle for a stable ARM64 version. The release workflow verifies the files and publishes them with checksums. Stock Gboard archives, build logs and signing keys stay outside this repository.

`./gradlew :extension:testReleases` runs the release selection tests. The **Keyboard updates** patch adds a settings entry and an opt-in, persisted JobScheduler job to the keyboard APK. The keyboard checks the GitHub release digest, package identity and signing certificate before using Android’s PackageInstaller. A higher version code wins. A rebuild with the same code can replace only a known earlier build.

Project signing certificate (SHA-256)

```text
46c171233e95e62bf403076e09766707b8b14a573fce7f8d66b61de0fce10ddb
```

Verify with `apksigner verify --print-certs gboard-hex.apk`. The keyboard registers Gboard’s own Android spell checker under the name **Gboard Hex** and keeps its language list and settings activity. The signature-protected relay endpoint remains for existing installations during migration. New releases ship one APK.
