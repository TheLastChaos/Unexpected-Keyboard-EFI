# Unexpected Keyboard EFI

An Android fork of Unexpected Keyboard for Czech and English, designed for the
cover and inner screens of the Samsung Galaxy Z Fold. The iPhone keyboard
inspired the simpler letter layout, the separate numbers and symbols page, and
the spacebar cursor trackpad. Everyday punctuation sits beside the spacebar,
and each letter shows a single shortcut hint.

## What changed

- **Simpler typing layout.** Czech / English (Simple) is a QWERTZ layout with
  dedicated comma and period keys. Tap **123** for a numbers and symbols page
  that stays open while you type, then tap **ABC** to return. You can also
  enable a number row with symbol shortcuts on the letter page.
- **Spacebar gestures.** Swipe up or down to switch the language for word and
  sentence corrections. Swipe left or right to move the cursor, or hold the
  spacebar to use the whole keyboard as a four-direction cursor trackpad.
- **Czech accents.** Type the letter first, then tap **´** beside **L** or
  **ˇ** beside **M** to change the letter before the cursor. Beside **M**, the
  key shows **˚** after a U and can turn `u` into `ů`.
- **Editing shortcuts.** Swipe **A** up to select the current word or down to
  select all. Swipe **C** to copy, **V** to paste, or Backspace left to delete
  a word. Swipe diagonally up-left from Enter or Search to use dictation
  when available.
- **Corrections before completions.** Word suggestions follow the word you
  are editing, including after a space. Czech and English spelling and
  grammar corrections rank ahead of long-word completions. Tap location helps
  rank likely typos. The bar skips next-word predictions.
- **Optional offline sentence correction.** Import Czech and English model
  packs separately. The sentence area adapts to the available keyboard width
  and has controls for text size and the number of proposals. Tap a proposal
  to apply it. Sentence inference runs on the device.

## Get started

[Download the Android APK (debug build)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/Unexpected-Keyboard-debug.apk)

Install the APK and open **Unexpected Keyboard (Debug)**. Tap **Enable keyboard**
to enable it in Android settings, then **Select keyboard** to start using it.

New installs select **Czech / English (Simple)** by default. On an existing
install, choose it under **Layouts** in keyboard settings. Swipe diagonally
up-right from **123** to open those settings. Install the word dictionaries
you want to use, or follow the model pack guides to add offline sentence
correction. Letter shortcuts can be edited in the app's custom layout editor.

[Custom layouts and remapping](doc/Custom-layouts.md)

## Sentence model downloads

Download an inference-ready ZIP and keep it intact. In **Suggestions → Sentence
model packs**, choose the matching language, then **Import model pack**.
Each manual includes the steps to rebuild the pack and its published SHA-256.

| Language | Complete ZIP | Build manual |
| --- | --- | --- |
| Czech | [Download (382.6 MiB)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/ufal-czech-gec.zip) | [Build the Czech pack](doc/Czech-sentence-model.md) |
| English | [Download (765.1 MiB)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/english-gec-bart-base.zip) | [Build the English pack](doc/English-sentence-model.md) |

## Upstream Unexpected Keyboard

The store badges, screenshots, and translation project below refer to the
original [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard).

---

⚠️ Google wants to kill the open-source Android community.

See [keepandroidopen.org](https://keepandroidopen.org/) and the [F-Droid blog](https://f-droid.org/en/2025/09/29/google-developer-registration-decree.html).

---

<p align="center">
<img src="./logo.hex.svg" alt="logo" width="250"/>
</p>

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/juloo.keyboard2/)
[<img src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png"
     alt="Get it on Google Play"
     height="80">](https://play.google.com/store/apps/details?id=juloo.keyboard2)

Lightweight and privacy-conscious virtual keyboard for Android.

https://github.com/Julow/Unexpected-Keyboard/assets/2310568/28f8f6fe-ac13-46f3-8c5e-d62443e16d0d

The main feature is that you can type more characters by swiping the keys towards the corners.

This application was originally designed for programmers using Termux.
Now perfect for everyday use.

This application contains no ads and is open source.

Usage: to apply the symbols located in the corners of each key, slide your finger in the direction of the symbols. For example, the Settings are opened by sliding in the left down corner.

| <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Screenshot-1" /> | <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Screenshot-2"/> | <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Screenshot-3"/> |
| --- | --- | --- |
| <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="Screenshot-4" /> | <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Screenshot-5" /> | <img src="/fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Screenshot-6" /> |

## Help translate the application

Improve the application translations [using Weblate](https://hosted.weblate.org/engage/unexpected-keyboard/).

[<img src="https://hosted.weblate.org/widget/unexpected-keyboard/multi-auto.svg" alt="État de la traduction" />](https://hosted.weblate.org/engage/unexpected-keyboard/)

## Contributing

For Android SDK and development setup, see [Contributing](CONTRIBUTING.md).
From PowerShell in the repository root, initialize the submodules, run the
unit tests, and build the debug APK.

```powershell
git submodule update --init --recursive
$env:PYTHONUTF8 = '1'
.\gradlew.bat testDebugUnitTest assembleDebug
```

The build produces `build/outputs/apk/debug/Unexpected-Keyboard-debug.apk`.
The model pack guides above cover exporting and importing the optional weights.

## Acknowledgement

The spell checking feature has been funded through through [NGI Mobifree Fund](https://nlnet.nl/mobifree), a fund established by [NLnet](https://nlnet.nl) with financial support from the European Commission's [Next Generation Internet](https://ngi.eu) program. Learn more at the [NLnet project page](https://nlnet.nl/project/UnexpectedKeyboard).

[<img src="https://nlnet.nl/logo/banner.png" alt="NLnet foundation logo" width="20%" />](https://nlnet.nl)
