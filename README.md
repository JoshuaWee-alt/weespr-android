# Weespr Keyboard for Android

An offline voice keyboard. Switch to it, tap the mic, speak, and your words go in at the cursor, in any app.

Speech is turned into text on the phone itself. The app does not ask for the internet permission, so Android blocks it from connecting at all.

<img src="docs/keyboard.png" width="380" alt="The Weespr keyboard: undo, settings and mic on top, then a row of symbols, then switch keyboard, space, backspace and Enter">

## What it does

- **Only the punctuation you say.** The speech model's own guesses at full stops and commas are removed. Prefer automatic punctuation? There is a setting for it.
- **Numbers as figures.** "Five percent" becomes `5%`, "five dollars" becomes `$5`.
- **Filler words removed.** "Um", "uh", "erm" and others. You can edit the list.
- **Symbols and Enter while you talk.** Tap one mid-sentence and it goes in at that point in your speech.
- **Slide on the space bar** to move the cursor.
- **One-tap undo** for the last dictation.
- **Off in password fields.**
- **Light and dark themes**, a mic on the left or right, and symbol keys you can change.

English only.

### Spoken symbols

| Say | Get |
|---|---|
| full stop | `.` |
| comma | `,` |
| question mark / exclamation mark | `?` / `!` |
| slash / hyphen | `/` / `-` |
| colon / semicolon | `:` / `;` |
| open bracket / close bracket | `(` / `)` |
| line break | a new line |
| new paragraph | a blank line, then a new line |

These always convert, wherever you say them. Each can be switched off or changed in the settings. "Period" always stays a word.

## Requirements

- Android 11 or later, on a 64-bit ARM phone
- About 700 MB of free storage and 1 GB of free memory for the larger speech model
- For now, a computer to build and install it. There is no ready-made APK yet.

Developed and used on a Samsung Galaxy S24 Ultra. Other phones are untested.

## Build it

The commands below are for macOS with Homebrew. On Linux, install JDK 17 and the Android command-line tools your usual way.

**1. Tools**

```sh
brew install openjdk@17 && brew install --cask android-commandlinetools
export JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=$HOME/Library/Android/sdk
sdkmanager --sdk_root=$ANDROID_HOME platform-tools "platforms;android-35" "build-tools;35.0.0"
```

**2. Speech library** (about 50 MB, not kept in this repo)

```sh
curl -fL --create-dirs -o app/libs/sherpa-onnx-1.13.8.aar \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar
```

**3. Speech model** (about 630 MB unpacked, not kept in this repo)

```sh
mkdir -p models/parakeet-unified-en-0.6b
curl -fL https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming.tar.bz2 \
  | tar xj --strip-components 1 -C models/parakeet-unified-en-0.6b
```

**4. Test and build**

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Install it

1. On the phone, turn on USB debugging in Developer options, then connect it. On a Samsung, Auto Blocker may need to be off.
2. Run `scripts/install.sh`. It installs the app and copies over the speech model.
3. Open **Weespr Keyboard** on the phone and follow the setup card: allow the microphone and enable the keyboard.
4. In any text box, switch to Weespr with Android's keyboard switcher.

To update, pull the latest code, build, and run the script again. Your settings and the model stay.

## Privacy

- No internet permission. The About screen in the app checks this and shows the result.
- Audio is held in memory only while it is turned into text. It is never saved.
- Dictated text is never logged.

## Known limits

- Hiding the keyboard part way through a dictation loses that dictation.
- Where Enter means Send or Search, Enter is ignored while you are talking.
- In apps that insert long text slowly, such as Samsung Notes, dictations with line breaks take a moment longer, because each paragraph is waited for.

## How the code is laid out

Everything is under `app/src/main/java/com/joshua/weespr/`.

| Package | What |
|---|---|
| `core` | Text rules: punctuation, numbers, fillers, capitals. Plain Kotlin, unit tested |
| `engine` | Recording, pause detection and speech recognition |
| `ime` | The keyboard, and how text goes into other apps |
| `ui` | The settings app |
| `data` | Saved settings |

## Built with

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), which runs the speech model on the phone
- NVIDIA's Parakeet speech models, in the versions converted for sherpa-onnx
- Kotlin and Jetpack Compose

## Licence

[MIT](LICENSE), for the code in this repo. The speech library and models are separate downloads with their own licences.
