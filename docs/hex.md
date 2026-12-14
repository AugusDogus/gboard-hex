# Get Hex for dictation

Hex is available from [Google Play](https://play.google.com/store/apps/details?id=ly.anoma.hex) and the [official Hex Preview page](https://anoma.ly/hex/android). If you already have Hex, check **Labs → Dictation → Speech recognizer for apps** first. If the switch is there, turn it on and [continue with the keyboard](../README.md#install). You can skip the build below.

[Hex Preview 2675](https://github.com/anomalyco/hex/releases/tag/android-preview-2675) supports dictation in Hex’s own keyboard. It predates the [Android speech recognition service](https://github.com/anomalyco/hex/commit/5e82069248b980a62ec25846b00afff98e4967a9) that lets Gboard use Hex directly. The [upstream revision below](https://github.com/anomalyco/hex/tree/a094b85ec4c998110280c619954d3488b85e3074/android) includes the service. Both builds can display version 0.2.3, so check for the switch.

## Build the app

These steps build an unmodified debug APK from Hex’s public source. Once installed, Hex runs on the phone without a computer.

Install Git, JDK 21, the `patch` utility and the Android SDK. In Android Studio’s SDK Manager, enable **Show Package Details** and install Android SDK Platform 36, Build Tools 36.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME` to the SDK directory and `JAVA_HOME` to JDK 21.

In a new directory, run the following in a Linux or macOS terminal. The first build downloads dependencies and a speech model.

```sh
git init -q hex
cd hex
git remote add origin https://github.com/anomalyco/hex.git
git sparse-checkout init --cone
git sparse-checkout set android resources/audio/sounds
git fetch --depth=1 --filter=blob:none origin a094b85ec4c998110280c619954d3488b85e3074
git checkout --detach FETCH_HEAD
cd android
./gradlew :app:assembleDebug
```

## Install on your phone

1. Copy `app/build/outputs/apk/debug/app-debug.apk` from the `hex/android` directory to your phone and open it. If Android prompts you, allow your file manager to install the APK.
2. Open **Hex**, grant microphone permission and complete setup. If prompted, temporarily enable and choose the Hex keyboard.
3. Turn on **Labs → Dictation → Speech recognizer for apps**. [Install the keyboard](../README.md#install) or [try dictation](../README.md#connect-hex-for-dictation) if you already have it.

This build uses the package name `ly.anoma.hex` and your local debug signing key. If Android reports a signing conflict with an existing Hex installation, seek a compatible update from its original signer. Uninstalling Hex can erase settings and local data. Hex Preview uses a different package name and can coexist with this build.

For future builds, keep the same debug key. The keyboard’s updater only updates Gboard Hex. See [Hex’s Android build instructions](https://github.com/anomalyco/hex/tree/a094b85ec4c998110280c619954d3488b85e3074/android#build-and-run) for more detail.
