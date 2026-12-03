# Flipbook Studio

An Android app for making flipbook-style animation videos for **Instagram Reels** and **YouTube Shorts**,
with an **offline AI voiceover in English or Hindi**.

## ✨ Auto video from script (fully automatic)

Tap **Auto video from script**, write a script in English, Hindi or both, and tap **Create video**.
The app then does everything on the phone, offline:

1. Splits the script into sentences. Each sentence becomes one flipbook "page turn".
2. Makes the voiceover sentence by sentence, so it knows exactly when each sentence and word is spoken.
3. Picks a hand-drawn doodle for every sentence from its words, in English and Hindi
   (*money/पैसा* → ₹ coins, *book/कहानी* → open book, *tea/चाय* → cup, 36 doodles in total).
   Real objects win over hint words such as *today/आज* or *watch/देख*.
4. Draws each page: notebook paper, the doodle sketching itself and then moving (bounce, sway, pulse…),
   the sentence as a caption with the **current word highlighted in sync with the voice**, and a page-flip
   between sentences. Lines wobble slightly from page to page like a real flipbook.
5. Exports the MP4 (and saves it to the gallery). With **Both**, you get one English and one Hindi video.

The pages are saved as a normal project, so you can still open them in the editor and change anything.

Sample auto-made pages (English + Hindi): [preview/auto-pages.png](preview/auto-pages.png).
All doodles: [preview/doodles.png](preview/doodles.png).

## Manual mode

1. **Draw pages** on a 9:16 canvas (1080×1920) with pen, eraser, colours, brush size and undo.
   *Onion skin* shows the previous page faintly so each drawing lines up with the last.
2. **Import pictures** from the gallery as pages (fill/crop or fit).
3. **Preview** the flipbook and set its speed (1–24 pages per second).
4. **Write a voiceover script** in English and/or Hindi, pick a voice and speed, and generate it
   on the phone. No internet is needed.
5. **Choose the audio** for the video: English, Hindi, **both** (two videos) or silent.
6. **Export an MP4** (H.264 + AAC, 1080×1920, 30 fps). It is saved to `Movies/FlipbookStudio`,
   and buttons share it straight to Instagram, YouTube or any other app.

## Voices (Kokoro-82M, offline)

| Language | Voices |
|---|---|
| English | Heart (best), Bella, Nicole, Michael, Fenrir, Puck, Emma (UK), George (UK) |
| Hindi   | Alpha, Beta (female), Omega, Psi (male) |

The speech engine is [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0), int8 build
`kokoro-int8-multi-lang-v1_0`, run with [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0).
Text is converted to phonemes with espeak-ng through
[piper-phonemize](https://github.com/csukuangfj/piper-phonemize).
English quality is very good. Kokoro's Hindi voices are rated grade C: understandable, but less natural.

## Build

Requirements: JDK 17+, Android SDK (platform 35), Gradle 8.9+.

```bash
./scripts/fetch_models.sh        # downloads the 136 MB voice model + native libraries
gradle assembleRelease           # or ./gradlew if you add a wrapper
```

APKs are written to `app/build/outputs/apk/release/`:

- `app-arm64-v8a-release.apk`: almost every phone made after 2017
- `app-armeabi-v7a-release.apk`: older 32-bit phones

Each APK is about 165 MB because the voice model is inside it.

### Tests

`gradle testReleaseUnitTest` runs Robolectric tests that check sentence splitting and doodle choice,
and render sample pages to `app/build/auto-preview/`.

The GitHub Actions workflow in `.github/workflows/build-apk.yml` builds both APKs on every push.
Download them from the run's **Artifacts**.

### Signing

Without a keystore the release APK is signed with the debug key, which is fine for installing on your own phone.
To sign with your own key, set `FLIPBOOK_KEYSTORE`, `FLIPBOOK_KEYSTORE_PASSWORD`,
`FLIPBOOK_KEY_ALIAS` and `FLIPBOOK_KEY_PASSWORD` before building.

## Licences

App code: yours. Kokoro-82M weights and sherpa-onnx: Apache-2.0.
piper-phonemize bundles **espeak-ng (GPL-3.0)**. If you distribute the APK publicly, GPL-3.0 terms apply to it.
