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

For spelling corrections, choose **Gboard Hex** under **Settings → System → Languages → Spell checker**. Tap a misspelled word to see corrections above the keys. If you installed the old **Gboard Hex spell check** app, switch to **Gboard Hex** before uninstalling it. If an app stops checking spelling after a keyboard update, reopen the text field or restart that app.

## Automatic updates

On Android 14 or newer, tap the gear on the patched keyboard. Open **Keyboard updates**, switch on **Automatic updates** and enable **Allow from this source** in Android settings. Return to the keyboard and tap **Check for updates** to check immediately.

Gboard Hex checks GitHub about every six hours while idle, including on mobile data. If an app is connected to the built-in spell checker, automatic updates wait for the next check. Close active editors before updating manually. Gboard Hex verifies the package, signing certificate, version and SHA-256 before asking Android to install a stable build. Android can still require confirmation. Turn the switch off to stop automatic checks.

**Moving from the old updater?** Install the latest keyboard over your existing one, then enable automatic updates in the keyboard. Once the switch stays on, uninstall **Gboard Hex Updates**.

## Compatibility and trust

Tested with Gboard 18.8.3 on a Pixel 8 Pro running Android 17. Gboard changes can break the patches. [Releases](https://github.com/AugusDogus/gboard-hex/releases) include the patch bundle and checksums if you prefer to [build your own](docs/development.md).

A keyboard can read what you type. Only install builds you trust. The patched APK has a different signature from Google’s and retains Gboard’s network features. If Hex is unavailable, Gboard can fall back to its own voice typing.

Independent project. No affiliation with Google, Hex or Morphe. [GPL-3.0-or-later](LICENSE) covers the patch and update code. Gboard belongs to Google.

The keyboard update screen uses the [Hex Android mark](https://github.com/anomalyco/hex/blob/dev/android/app/src/main/res/drawable/hex_mark.xml) under the [MIT license](docs/hex-license.txt).
