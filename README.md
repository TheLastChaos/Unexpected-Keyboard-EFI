# Unexpected Keyboard EFI

An Android fork of Unexpected Keyboard for Czech and English, designed for the
cover and inner screens of the Samsung Galaxy Z Fold.

## Intended use

The simplified layouts are for people moving from an iPhone to Android who
want typing to feel familiar. Tap letters as usual, use **123** and **ABC** to
move between the letter and symbols pages, and hold the spacebar to move the
cursor. The letter page keeps **,** and **.** beside the spacebar. Swipes add
editing actions to the keys already under your thumbs.

Choose **Czech / English (Simple)** for QWERTZ with dedicated Czech accent keys,
or **Czech / English (Simple QWERTY)** for the QWERTY arrangement. The
**English (Simple QWERTZ)** and **English (Simple QWERTY)** variants use that
space for wider keys. All four use the same editing gestures.

| Key | Gesture | Result |
| --- | --- | --- |
| Backspace | Swipe left | Delete the previous word |
| **V** | Swipe down / up | Paste / open clipboard history |
| **C** | Swipe up or down | Copy the selection |
| **A** | Swipe up / down | Select the word at the cursor / select all |
| Spacebar | Swipe left or right | Move the cursor |
| Spacebar | Swipe up or down | Switch the language for word and sentence corrections |
| Spacebar | Hold and drag | Use the keyboard as a cursor trackpad |
| **123** or **ABC** | Swipe up | Cycle the layouts you added in Settings |
| **123** or **ABC** | Swipe diagonally up-right | Open keyboard settings |
| Enter or Search | Swipe diagonally up-left | Start dictation when available |

With a Czech / English layout, type a letter first, then tap **´** beside
**L** or **ˇ** beside **M** to add the accent. The key beside **M** shows
**˚** after a U and can turn `u` into `ů`.

### Clipboard history and text replacements

Enable clipboard history in the history panel. Use **Settings → Clipboard**
to choose how many clips to keep and how long to keep them.

Under **Typing → Text replacements**, save a shortcut and the text it should
expand to. For example, save `ss` as `:-)`, then type `ss` followed by Space
or punctuation. Set the default trailing-space behavior there, then override
it on any saved replacement. Choose **No space** for a form field that expects
an exact value. Press Backspace immediately after an expansion to restore the
shortcut and the Space or punctuation you originally typed.

### Word suggestions and sentence corrections

Word suggestions follow the word you're editing, including after a space.
Install the Czech or English word dictionary for spelling and grammar
suggestions. The optional offline sentence model packs offer full sentence
corrections separately. Tap a proposal to apply it.

## What changed

- **Layout picker.** The four simplified layouts appear first in **Add an
  alternate layout**. Upstream layouts appear below **Legacy original layouts**.
- **Customization.** Enable a number row with symbol shortcuts on the letter
  page, or customize the letter swipes in the app's custom layout editor.
- **Word suggestions.** Ranking prioritizes spelling and grammar corrections
  over long-word completions and uses tap location to identify likely typos.
- **Sentence corrections.** The suggestion area adapts to the available
  keyboard width. Adjust the text size and number of proposals in Settings.
  The models run on the device.

## Get started

[Download the previously published Android APK (debug build)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/Unexpected-Keyboard-debug.apk)

Install the APK and open **Unexpected Keyboard (Debug)**. Tap **Enable keyboard**
to enable it in Android settings, then **Select keyboard** to start using it.
The build instructions below produce an APK from the current source.

New installs select **Czech / English (Simple)**, the QWERTZ variant with accent
keys. On an existing install, open keyboard settings to select a simplified
layout or add another one.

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
