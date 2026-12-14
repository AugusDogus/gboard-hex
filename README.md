<h1 align="center">Gboard Hex</h1>

<p align="center"><strong>Type with Gboard. Dictate with Hex.</strong></p>

<p align="center">
  <a href="#install">Get started</a> ·
  <a href="https://anoma.ly/hex/android">Hex for Android</a> ·
  <a href="https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex.apk">Download keyboard APK</a> ·
  <a href="#automatic-updates">Updates</a> ·
  <a href="docs/development.md">Build from source</a>
</p>

<p align="center">
  <img src="docs/media/keyboard.svg" width="660" alt="Illustrated demo of a tap on Gboard’s microphone, the listening indicator, and the finished message appearing in the text field.">
</p>

Tap the mic, speak, then tap again. [Hex](https://github.com/anomalyco/hex) transcribes on your phone and inserts the finished text. You can go straight back to glide typing, suggestions and clipboard history.

Gboard Hex installs alongside Google’s Gboard. **One APK** includes the keyboard, spell checker and updater. Hex runs as a separate app.

## Install

**ARM64 · Android 12L or later** · Tested on a Pixel 8 Pro running Android 17 with Gboard 18.8.3.

1. **Check [Hex for Android](https://anoma.ly/hex/android).** Allow microphone access and turn on **Labs → Dictation → Speech recognizer for apps**. That switch is required for Gboard’s mic. If it’s missing, as in Preview 2675, [use a compatible Hex build](docs/hex.md).
2. **[Download the keyboard APK](https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex.apk)** and open it. If prompted, allow installation from your browser or file manager.
3. **Enable Gboard Hex.** Go to **Settings → System → Keyboard → On-screen keyboard**. Enable the new Gboard, then select it in Android’s keyboard picker.
4. **Try dictation.** Tap the mic in a text field, grant microphone access if prompted, say “the green apple,” then tap again.

> [!TIP]
> Both keyboards can appear as **Gboard**. Tap the gear. If you see **Keyboard updates**, you’re using Gboard Hex.

## Spell checking

Search Android Settings for **Spell checker**. On Pixel, open **System → Keyboard → Spell checker**. Turn on **Use spell checker** and choose **Gboard Hex** as the default.

In a supported app, tap a misspelling like `speling` to see **spelling** above the keys.

## Automatic updates

On **Android 14 or later**, tap the gear → **Keyboard updates** → **Automatic updates**. Enable **Allow from this source** for the patched Gboard, then return and tap **Check for updates**.

The keyboard checks GitHub about every six hours while idle, including on mobile data. It waits if the spell checker is in use. Android may ask for confirmation. No computer is needed. Hex updates separately.

For manual updates, save your drafts, close the apps you were typing in, and install the [latest APK](https://github.com/AugusDogus/gboard-hex/releases/latest/download/gboard-hex.apk) over your current copy.

## Help

<details>
<summary><strong>How can I tell Hex handled my dictation?</strong></summary>

If your Hex build includes **Labs → Diagnostics**, open it right after dictating. Under **Last dictation**, look for “as the phone’s speech recognizer” and check that the recording duration matches your test.

</details>

<details>
<summary><strong>Moving from the old helper apps</strong></summary>

Update the keyboard first. Then remove each helper once its replacement works.

- Before removing **Gboard Hex spell check**, select **Gboard Hex** in Android’s spell checker settings and test a correction.
- Before removing **Gboard Hex Updates**, grant the keyboard its own install permission and check that **Automatic updates** stays on.

</details>

<details>
<summary><strong>The mic still uses Google voice typing</strong></summary>

Check that both apps have microphone permission and **Speech recognizer for apps** is on in Hex. In the patched keyboard’s **Voice typing** settings, turn off **Assistant voice typing** if available.

</details>

<details>
<summary><strong>Spelling stopped working after an update</strong></summary>

Android can keep a disconnected spell-check session open across apps. Save your drafts, then close and reopen the app you were typing in during the update. If it stays running, use **App info → Force stop** for that app and reopen it.

</details>

## Privacy and trust

Hex processes speech locally. Gboard receives the text and retains its network features. **If Hex is unavailable, Gboard can fall back to its own voice typing.**

A keyboard can read what you type. The [release APK](https://github.com/AugusDogus/gboard-hex/releases/latest) carries this project’s signature. The updater verifies the package, signing certificate, version and SHA-256 digest. [Verify a download](docs/development.md#verify-a-release) or [build your own](docs/development.md).

Independent [Morphe](https://github.com/MorpheApp/morphe-manager) patch. No affiliation with Google, Hex or Morphe. [GPL-3.0-or-later](LICENSE) covers the patch and updater code. Gboard belongs to Google. The [Hex mark](https://github.com/anomalyco/hex/blob/dev/android/app/src/main/res/drawable/hex_mark.xml) is used under the [MIT license](docs/hex-license.txt).
