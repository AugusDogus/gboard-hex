# Building Gboard Hex

This guide covers the keyboard. For the separate Android app that transcribes speech, see [Get Hex for dictation](hex.md).

## Verify a release

Download `gboard-hex.apk` and `SHA256SUMS` from the [same release](https://github.com/AugusDogus/gboard-hex/releases/latest). In that directory, run the following with Android SDK Build Tools on your path. On macOS, substitute `shasum -a 256 -c` for `sha256sum --check`.

```sh
grep -F '  gboard-hex.apk' SHA256SUMS | sha256sum --check
apksigner verify --print-certs gboard-hex.apk
```

The first command should print `gboard-hex.apk: OK`. Compare the **Signer #1 certificate SHA-256 digest** with this project’s signing certificate. Stop if either check fails.

```text
46c171233e95e62bf403076e09766707b8b14a573fce7f8d66b61de0fce10ddb
```

## Build the keyboard

Use Linux with Bash, curl, GNU coreutils, JDK 21, Android SDK Platform 36 and Build Tools 36.0.0. Set `ANDROID_HOME` and put the JDK on your path. For the full build, supply an ARM64 Gboard XAPK from your own Play installation. Start in the root of this repository.

```sh
scripts/patch_gboard.sh /path/to/gboard.xapk build/local
(cd build/local && sha256sum --check SHA256SUMS)
```

The script verifies the Morphe downloads, runs the release selection tests and writes `build/local/gboard-hex.apk`. It uses the same patch selection as the public release.

Morphe creates a signing key on the first local build. Keep it private and back it up. The built-in updater accepts only project-signed keyboards, so update personal builds with the same local key.

## Build just the patch bundle

```sh
./prepare-deps.sh
./gradlew :patches:build
```

In Morphe Manager, open **Sources → Add → Local** and choose `patches/build/libs/gboard-hex-voice-0.1.0.mpp`. Select **Hex engine** for dictation from Gboard’s mic. Leave the separate **Hex voice typing** patch off. It switches keyboards or opens a sheet.

## How the mic works

The patch locates the speech recognizer factory, listener and result builder from stable strings and calls in the current Gboard build. It installs a proxy for the speech engine and uses Android’s speech recognizer API to call Hex. An additional binding lets Hex use the foreground keyboard’s microphone capability during dictation.

Gboard draws the mic ring from Hex’s audio levels. While Hex listens, the proxy sends empty updates to keep the session open. The finished transcript arrives as one result. If a required fingerprint changes, the patch build stops.

## Releases

Public builds use reviewed boolean and numeric flags from a generic Android emulator. They contain no imported keyboard preferences. Run `python3 scripts/stock_flags.py generate` after editing the snapshot. Keep local device dumps and generated overrides out of commits.

The build service stages a signed keyboard APK and a Morphe bundle for a stable ARM64 version. The release workflow verifies the files and publishes them with checksums. Stock Gboard archives, build logs and signing keys stay outside this repository.

`./gradlew :extension:testReleases` runs the release selection tests. The **Keyboard updates** patch adds a settings entry and an opt-in, persisted JobScheduler job to the keyboard APK. The keyboard checks the GitHub release digest, package identity and signing certificate before using Android’s PackageInstaller. A higher version code wins. A rebuild with the same code can replace only a known earlier build.

## Spell checking

The keyboard registers Gboard’s own Android spell checker as **Gboard Hex** and keeps its language list and settings activity. The signature-protected endpoint supports older installations that still use the separate helper.

Android can retain a disconnected spell-check session after an APK replacement. Before downloading and again before committing an automatic update, the keyboard checks for connected spell-check clients. If it finds one, it defers to the next scheduled check. Manual updates skip this check.
