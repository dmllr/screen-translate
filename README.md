# Screen Copy & Translate

**Copy or translate anything on your Android screen, fully offline.**

Copy & Translate puts a small floating button on top of your apps. Tap it, and the text on
screen is replaced by a translation, right where the original was. Or turn translation off and
copy any text you see, even text that apps won't let you select. It works in games, manga readers, chat
apps, menus: anything you can see, including text inside images.

Everything runs on your phone. There are no accounts, no cloud APIs and no Google services.
After a one-time model download, it works in airplane mode.

> **Download:** get the APK from the
> [latest release](https://github.com/dmllr/screen-translate/releases/latest).
> The app is early, but usable.

## Features

- **Tap to translate.** Tap the floating button and the whole screen is translated. Tap again to
  dismiss. Tap it while it works to cancel.
- **Copy any block.** Tap a translated block to copy its original text or its translation.
- **Copy mode.** Turn translation off and the button only marks the text on screen: tap a block
  to copy it, or copy all of it. No translation model is downloaded or loaded.
- **Screenshots to share.** Share the screen as it is, or with the translations drawn on it.
- **Assistant mode (optional).** Make Copy & Translate your assistant app and the assist gesture
  translates the screen, with no screen recording at all. Or let the gesture only bring the
  buttons, for when you mostly share screenshots.
- **Continuous mode (experimental).** Keeps the translation up to date as the screen changes,
  for example while you read a visual novel or scroll a chat.
- **Any language → your language.** The language of each text block is detected automatically,
  so a screen that mixes Japanese, English and Chinese is handled in one go. You can set a usual
  source language to use when detection is unsure.
- **Vertical text.** Vertical Japanese and Chinese (manga, novels) is read in the right order.
- **Blends in.** Translations are drawn on a background sampled from the app underneath, sized
  to fit the original block.
- **Private by design.** Screenshots never leave the device. The only network traffic is
  downloading the models you choose.

## Languages

**Translation** uses the models behind Firefox's built-in translation: about 60 languages
translate to English and back. A pair that doesn't involve English (for example
Japanese → German) goes through English automatically.

**Text recognition** covers these writing systems:

| Included in the base download | Optional add-ons |
|---|---|
| Japanese, Chinese (Simplified and Traditional), English, and other Latin-script languages (French, German, Spanish, Indonesian, …), Greek | Korean, Cyrillic (Russian, Ukrainian, Bulgarian, Serbian, …), Arabic script (Arabic, Persian, Urdu), Devanagari (Hindi, Marathi), Thai, Tamil, Telugu |

Hebrew, Bengali, Gujarati, Kannada and Malayalam can be translated, but there is no text
recognizer for them yet.

## Requirements

- Android 9 or newer
- A 64-bit ARM phone or tablet. x86_64 (emulators, Chromebooks) works too.
- About 90 MB of storage for Japanese → English. Each extra language direction adds 35–70 MB.

## Getting started

1. **Install** the APK from the
   [latest release](https://github.com/dmllr/screen-translate/releases/latest), or
   [build it yourself](#building-from-source).
2. **Pick your languages.** On the Home screen, choose *Translate into* and your usual source
   language.
3. **Download the models.** Tap **Download** under *Models needed*. This fetches the text reader,
   language detection and the translation models for your pair.
4. **Grant permissions.** *Draw over other apps* (for the floating button and the translations)
   and *Notifications* (shown while screen recording is on, with a Stop button).
5. **Start.** Tap **Show the floating button**. It stays over your apps, also after a restart,
   until you hide it. Open any app and tap it: the first time, allow screen recording.

### The floating buttons

While screen recording is off there is one button, which starts recording and translates.
While recording is on there are three:

| Button | What it does |
|---|---|
| ■ | Stop screen recording (back to the single button). |
| 文A / ✕ | Translate the screen / dismiss the translation. In continuous mode: refresh now. Long-press to switch between tap mode and continuous mode. |
| ⌜⌟ | Share a screenshot. With a translation showing, choose the original or the translated screen. |

Drag any button to move them; they snap to the nearest edge. With a translation showing, tap a
block (the small folded corner marks it) to copy its original text or its translation; tap
elsewhere to dismiss. Copying works in tap mode, where the translation layer takes touches.

After 15 seconds without use (**Settings → Floating buttons**) the buttons fold into a small bump
on the screen edge. Tap it to bring them back, or drag it up or down, for example away from an
edge zone the phone uses itself.

To remove the button, use **Hide the floating button** in the app. There is no notification while
recording is off, so Android may also remove the button after a long time unused; show it again
from the app.

### Assistant mode

Copy & Translate can be your digital assistant app: **Settings → Assistant → Open assistant
settings**, pick Copy & Translate, and turn on **Use screenshot**. Then the assist gesture (swipe
up from a bottom corner) or the assistant button shows the floating buttons and translates the
screen.

The buttons are then on demand: after the same idle time they disappear instead of folding into
a bump, and the translation goes with them once dismissed. Nothing is drawn over your apps between
uses, so Android shows no "displaying over other apps" notice, and the buttons are not restored
after a reboot. While screen recording is on they stay and fold as usual.

As the assistant, translation and screenshots use the system's assist screenshot, so no screen
recording is needed and the button set is translate (or dismiss) plus screenshot. Continuous
mode still needs recording. It replaces your current assistant, including its voice input: the
app does not recognize speech, so voice requests to the default recognizer fail.

### More languages

Open the **Models** tab. Download the translation directions you need (for example
*Korean → English*) and, for scripts outside the base set, the matching text reader add-on.
Models can be deleted from the same screen.

## Privacy

- Screen content is processed in memory on the device and is never stored or uploaded, except
  screenshots you share: the last three stay in the app's cache.
- The app connects to the internet only to download models, and only from their publishers:
  Mozilla (translation), PaddlePaddle on Hugging Face (text recognition) and Meta (language
  detection). Every file is checked against a known SHA-256 hash.
- No analytics, no ads, no accounts. ONNX Runtime's built-in telemetry is removed from the build.
- The app uses no Google Play Services, ML Kit or Google cloud APIs.

## Building from source

You need:

- Android Studio, or the Android SDK with NDK `29.0.14206865` and CMake `4.1.2`
- JDK 17+ (Android Studio's bundled JDK works)
- git
- Windows only: long paths enabled, because some dependency paths exceed 260 characters. In an
  admin PowerShell:
  `Set-ItemProperty HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem LongPathsEnabled 1`

```bash
git clone https://github.com/dmllr/screen-translate.git
cd screen-translate/src/screen-translate-android
./gradlew :app:installDebug
```

The first build downloads the native dependencies (pinned versions, into `_imported/`) and
compiles the translation engine for each CPU architecture. Expect 10–20 minutes; later builds
are quick.

Useful options:

```bash
# Build for one architecture only (much faster while developing)
./gradlew -Pscreentranslate.abis=arm64-v8a :app:installDebug   # phone
./gradlew -Pscreentranslate.abis=x86_64 :app:installDebug      # emulator

# Kotlin only, no native build: UI work and unit tests (the APK can't translate)
./gradlew -Pscreentranslate.skipNative=true :app:testDebugUnitTest

# Tests, lint and license-notice checks
./gradlew :app:check
```

Debug builds include a shell hook for testing models without the screen-capture flow:

```bash
adb shell "am broadcast -n com.eillance.screentranslate/.debug.DebugTranslateReceiver \
  --es from ja --es to en --es text '今日はいい天気ですね。'"
adb logcat -s DebugTranslate Marian
```

### Versioning

The version lives in [`VERSION`](VERSION) at the repo root (`MAJOR`, `MINOR`, `REVISION`, `BUILD`,
`RELEASE`). The app's `versionName` is `MAJOR.MINOR.REVISION.BUILD` and its `versionCode` is `RELEASE`.

Every local build that packages the app (assemble, install, bundle, build), debug or release,
whether you run it by hand, from a script or from the IDE, adds 1 to `BUILD` and writes it back to
`VERSION`. A build that packages the release variant (`assembleRelease`, `bundleRelease`,
`installRelease`, and the `assemble`/`bundle`/`build` aggregates) adds 1 to `RELEASE` too.
Tests, checks and lint change neither. Commit `VERSION` with your work.
CI builds never change `VERSION`. To build locally without a bump, add
`-Pscreentranslate.noVersionBump=true`. The version logic and its tests live in
[`buildSrc`](src/screen-translate-android/buildSrc) (`./gradlew -p buildSrc test`).

### Release signing

Release builds use the debug key unless a release key is set up. To use your own key, create
`keystore.config` at the repo root (git ignores it):

```properties
storeFile=path/to/release.jks   # absolute, or relative to the repo root
storePassword=...
keyAlias=...
keyPassword=...
```

If `keystore.config` or the keystore file is missing, the build prints a warning and signs with
the debug key. It doesn't fail.

### How it works

```
button tap → capture the screen (screen recording, or the assist screenshot when it is the assistant)
           → find text (PaddleOCR detector) → read it (PaddleOCR recognizers)
           → group lines into paragraphs → detect each paragraph's language (fastText + script rules)
           → translate (Bergamot, via English when needed)
           → draw the translations over the original text
```

### Project layout

```
screen-translate/
├── src/
│   ├── cmake/                         native dependencies (import_remote) and their patches
│   └── screen-translate-android/      the Android app (Gradle project)
│       ├── app/src/main/java/…        Kotlin: UI, capture, overlay, OCR and translation pipeline
│       ├── app/src/main/cpp/          JNI bridge to the translation engine
│       └── gradle/licenses.gradle.kts open-source notice generation
└── _imported/                         downloaded dependency sources (created by the build, not committed)
```

## Known limitations

- Continuous mode is experimental. Fast animations or video keep the screen "changing", so the
  translation waits until things settle. Tap the translate button to force a refresh.
- Without assistant mode, screenshots and translation need screen recording, which Android asks
  to confirm each time it starts.
- Translation between two non-English languages goes through English, which costs some accuracy.
- Translations of vertical text are drawn horizontally inside the original column area.
- On Android 12+, translations in continuous mode are slightly see-through: Android requires
  that for overlays that let touches pass to the app underneath.

## Acknowledgements

Copy & Translate is built on excellent open-source work:

- [Bergamot](https://github.com/mozilla/translations) and the Firefox Translations models by
  Mozilla (MPL-2.0), running on [Marian NMT](https://marian-nmt.github.io/)
- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) models by PaddlePaddle (Apache-2.0)
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) by Microsoft (MIT)
- [fastText](https://fasttext.cc/) language identification by Meta (MIT code; CC BY-SA 3.0 model)

The full list of components and their license texts is in the app under
**Settings → About → Open-source licenses**. Models are downloaded from their publishers and are
not redistributed with the app.
