<h1 align="center">Gboard Hex</h1>

<p align="center">Type with Gboard. Dictate with Hex.</p>

<p align="center">
  <a href="https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex.apk">Download APK</a> ·
  <a href="#install">Install</a> ·
  <a href="#automatic-updates">Automatic updates</a> ·
  <a href="docs/development.md">Development</a>
</p>

<p align="center">
  <img src="docs/media/keyboard.svg" width="660" alt="Illustration of Gboard with a glowing microphone and a waveform next to Listening.">
</p>

Tap Gboard’s mic, speak, then tap again. [Hex](https://github.com/anomalyco/hex/tree/dev/android) transcribes on your phone and inserts the finished text. The mic ring follows your voice. You can go straight back to glide typing, suggestions and clipboard history on the same keyboard.

This is a [Morphe](https://github.com/MorpheApp/morphe-manager) patch. The patched keyboard installs alongside the original Gboard, so you can switch back at any time.

## Install

1. **Set up Hex.** In Hex for Android, allow microphone access and turn on **Labs → Dictation → Speech recognizer for apps**. If that option is missing, you need a newer Hex build. Hex Preview 0.2.3 lacks it.
2. **Install [Gboard Hex](https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex.apk)** on an ARM64 phone. Under **Settings → System → Keyboard → On-screen keyboard**, enable the new Gboard and select it in the keyboard switcher. The two keyboards can have the same name.
3. **Tap the mic** in a text field. Allow microphone access if prompted. Words appear together when you stop. If Google handles dictation, check the Hex lab and turn off **Assistant voice typing** in the patched keyboard.

For spelling corrections in the suggestion strip, install the [spell checker](https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex-spell-relay.apk) once. Select **Gboard Hex spell check** under **Settings → System → Languages → Spell checker**. It reconnects when the keyboard updates, even in apps you left open.

## Automatic updates

On Android 14 or newer, install [Gboard Hex Updates](https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex-updater.apk). Tap **Open settings**, turn on **Allow from this source**, then return and tap **Finish setup**. Confirm the keyboard update once so Android recognizes the updater as its installer.

The phone checks GitHub about every six hours while idle, including on mobile data. It verifies the package, signing certificate, version and SHA-256 before asking Android to install a stable build. Android can still require confirmation. Open the updater to check the last result, retry or pause. No PC or GitHub account required.

## Compatibility and trust

Tested with Gboard 18.8.3 on a Pixel 8 Pro running Android 17. Gboard changes can break the patches. [Releases](https://github.com/AugusDogus/gboard-hex/releases) include the patch bundle and checksums if you prefer to [build your own](docs/development.md).

A keyboard can read what you type. Only install builds you trust. The patched APK has a different signature from Google’s and retains Gboard’s network features. If Hex is unavailable, Gboard can fall back to its own voice typing.

Independent project. No affiliation with Google, Hex or Morphe. [GPL-3.0-or-later](LICENSE) covers the patch and companion code. Gboard belongs to Google.

The updater uses the [Hex Android mark](https://github.com/anomalyco/hex/blob/dev/android/app/src/main/res/drawable/hex_mark.xml) under the [MIT license](docs/hex-license.txt).
