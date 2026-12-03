# Flipbook Studio

An Android app for making flipbook-style animation videos for **Instagram Reels** and **YouTube Shorts**,
with an **offline AI voiceover in English or Hindi**.

## What it does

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

The GitHub Actions workflow in `.github/workflows/build-apk.yml` builds both APKs on every push.
Download them from the run's **Artifacts**.

### Signing

Without a keystore the release APK is signed with the debug key, which is fine for installing on your own phone.
To sign with your own key, set `FLIPBOOK_KEYSTORE`, `FLIPBOOK_KEYSTORE_PASSWORD`,
`FLIPBOOK_KEY_ALIAS` and `FLIPBOOK_KEY_PASSWORD` before building.

## Licences

App code: yours. Kokoro-82M weights and sherpa-onnx: Apache-2.0.
piper-phonemize bundles **espeak-ng (GPL-3.0)**. If you distribute the APK publicly, GPL-3.0 terms apply to it.
