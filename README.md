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

Pages are drawn straight into the video encoder, so nothing half-made is left behind.

### 🎌 Anime cartoon story style (default)

Choose **Anime cartoon story** under *Video style*. Instead of doodles, the app animates the story like a
cartoon, still fully offline:

- **One main character for the whole story**: a chibi anime boy or girl (big eyes with highlights, hair,
  outfit). The look comes from the video name, so the English and Hindi videos of a story share the same
  character. *Main character* can be set to *From the story* (he/she, था/थी…), *Girl* or *Boy*.
- **Acting**: expressions (happy, sad with tears, scared, surprised, angry, sleepy, thinking, in love),
  blinking, **lip-sync from the loudness of the voice**, and poses (walk, run, wave, phone at the ear,
  point, jump, sit, sleep, think, look around, fly).
- **Places**: meadow, railway station, city street, bedroom, forest, sea and beach, mountains, sky,
  classroom; in **day, evening or night** (a time like *12:09 AM* counts too), with **rain or fog**.
  Places, time and weather carry over until the story changes them.
- **Side characters**: a friend, a ghost (*shadow, someone, भूत…*) or a bird.
- **Directing**: wide, medium and close-up shots, slow push-ins and pans, a camera shake and white flash
  on *suddenly / अचानक*, manga focus lines, speed lines, sparkles, hearts, gloom, anger marks,
  falling petals, fireflies, twinkling stars, diagonal wipes when the place changes and quick cross-fades
  otherwise.
- The object a sentence talks about (phone, star, gift, trophy, ₹…) pops up in a bubble, and the
  sentence is shown as anime subtitles with the spoken word highlighted.

### 🤖 AI scenes style

Choose **AI scenes**: the app paints **a new anime picture for every sentence**, made from what the sentence
says plus the place, time, weather, feeling and action the story planner found, with the same main
character described in every picture. The pictures then get the same camera moves, effects, wipes and
subtitles as the cartoon style. Two painters:

- **☁️ Online AI** (any phone, about 10 s per scene): any service with an OpenAI-style
  `images/generations` endpoint. Presets for OpenAI and Together AI (FLUX), or *Other* with your own
  address and model. You enter your own API key; it is kept only on the phone. The service usually
  charges per picture.
- **📱 On this phone** (offline, free): an 8-bit LCM-Dreamshaper v7 model (MIT licence) that the app
  downloads once (1.3 GB) from
  [huggingface.co/ligxt/flipbook-studio-anime-lcm-int8](https://huggingface.co/ligxt/flipbook-studio-anime-lcm-int8).
  It runs with ONNX Runtime on the CPU in 4 steps at 448×768. The UNet's attention blocks are replaced by
  ONNX Runtime's `MultiHeadAttention` operator, so it never builds the full attention matrix: peak memory
  about 1.2 GB instead of 6.7 GB. Needs a 64-bit phone with about 8 GB of memory; the voice model is freed
  while painting. Expect well under a minute per scene on a recent flagship (about 25 s on a 4-core desktop CPU).

**20 art styles**: anime cinematic, pastel clay 3D, mythological comic book, minimal gold line art,
toy bricks, chalkboard, cinematic 3D CGI, pixel art, premium flat vector, divine glowing line art,
retro low-poly 3D, watercolor, 3D cartoon movie, silhouette, claymation, paper cutout, rotoscope,
stop motion, puppet and 2D hand drawn. Clay, bricks, stop motion and puppet pictures move in small
stop-motion jumps. Online services paint every style themselves. The small on-phone model ignores many
style words, so its pictures go through a style filter (chalk lines on a board, gold or glowing lines
on navy, flat vector shapes, paper layers with shadows, watercolor washes, comic ink and halftone,
cel-shaded outlines, low-poly triangles, crisp pixels). Clay, bricks, felt and 3D-render styles are
marked *best with online AI* when the on-phone painter is chosen.
Sample of every style with the on-phone model: [preview/ai-art-styles.png](preview/ai-art-styles.png).

English sentences are used word for word in the picture descriptions. For Hindi-only scripts the
descriptions come from the story planner (place, time, feeling, action, objects), and with **Both**
the Hindi video reuses the English video's pictures when the sentences line up.
Sample: [preview/ai-scenes-station.png](preview/ai-scenes-station.png).

**🖼️ My own pictures**: pick one picture per sentence (for example anime art you made with an AI image
app) and the app animates them the same way: slow zoom and pan, shake on *suddenly*, weather, manga
effects, wipes and subtitles in sync with the voice. Pictures are cropped to 9:16 and repeat if there
are fewer pictures than sentences.

Sample frames: [preview/anime-station.png](preview/anime-station.png),
[preview/anime-golu.png](preview/anime-golu.png), characters [preview/anime-characters.png](preview/anime-characters.png),
places [preview/anime-places.png](preview/anime-places.png).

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
pip install patchelf               # used by the fetch script
./scripts/fetch_models.sh        # downloads the 136 MB voice model + native libraries
gradle assembleRelease           # or ./gradlew if you add a wrapper
```

APKs are written to `app/build/outputs/apk/release/`:

- `app-arm64-v8a-release.apk`: almost every phone made after 2017
- `app-armeabi-v7a-release.apk`: older 32-bit phones

Each APK is about 165 MB because the voice model is inside it.

### Tests

`gradle testReleaseUnitTest` runs Robolectric tests that check sentence splitting and doodle choice,
and render sample pages to `app/build/auto-preview/` and anime frames to `app/build/anime-preview/`.
With `AI_MODEL_DIR` pointing at the downloaded on-phone model, `LcmPipelineTest` and
`AnimeEngineTest.paintsAiScenesForTheStory` also run the image pipeline on the computer.

The GitHub Actions workflow in `.github/workflows/build-apk.yml` builds both APKs on every push.
Download them from the run's **Artifacts**.

### Signing

Without a keystore the release APK is signed with the debug key, which is fine for installing on your own phone.
To sign with your own key, set `FLIPBOOK_KEYSTORE`, `FLIPBOOK_KEYSTORE_PASSWORD`,
`FLIPBOOK_KEY_ALIAS` and `FLIPBOOK_KEY_PASSWORD` before building.

## Licences

App code: yours. Kokoro-82M weights and sherpa-onnx: Apache-2.0.
piper-phonemize bundles **espeak-ng (GPL-3.0)**. If you distribute the APK publicly, GPL-3.0 terms apply to it.
