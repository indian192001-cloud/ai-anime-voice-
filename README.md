# AnimeVoice AI

Offline anime-style AI voice studio for Android (arm64-v8a only). Kotlin + Jetpack Compose,
speech generated on-device by **sherpa-onnx Offline TTS** running the **Kokoro** model.

## What it does
- Six original voice presets (energetic pirate hero + crewmate, cool sorcerer, two determined ninjas, intense soul reaper). They are archetypes built from Kokoro speakers plus tuned speed/pitch, not recordings or clones of real characters or actors.
- Real neural text-to-speech (no simulation). Generate, play, pause/resume, stop.
- Speed and pitch controls. Pitch is applied by generating at speed/pitch and resampling by pitch (Kokoro has no native pitch input), so formants shift slightly with pitch.
- Export the generated audio as 16-bit mono WAV through the system file picker (no storage permission needed).
- One-time model download with progress, speed, pause/resume (HTTP Range), retry, free-space check and a mobile-data warning. The model is unpacked to app-private storage and reused on every launch; delete it from the app if you want the space back.
- After the model is installed, generation uses only local files; the INTERNET permission is used for the download only.

## Verified against official sherpa-onnx sources
| Item | Value | Source |
|---|---|---|
| Android dependency | `com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v1.13.5` (JitPack, note the `v`) | "Java for Android" docs page |
| Kotlin API | `OfflineTts`, `OfflineTtsConfig`, `OfflineTtsModelConfig`, `OfflineTtsKokoroModelConfig(model, voices, tokens, dataDir, lexicon)`, `generateWithCallback(text, sid, speed, callback)` | `sherpa-onnx/kotlin-api/Tts.kt` |
| Model | `kokoro-multi-lang-v1_0.tar.bz2` from the `tts-models` release | Kokoro pre-trained models page |
| Files used | `model.onnx`, `voices.bin`, `tokens.txt`, `lexicon-us-en.txt`, `lexicon-zh.txt`, `espeak-ng-data/` | same page / official Kotlin test |
| Speaker ids | 5 af_kore, 7 af_nova, 13 am_eric, 14 am_fenrir, 17 am_onyx, 18 am_puck | same page (53/54-speaker table) |
| Sample rate | 24 000 Hz | same page |

## Build
1. Open the `AnimeVoiceAI` folder in Android Studio (JDK 17, Android SDK 35). `gradle/wrapper/gradle-wrapper.properties` pins Gradle 8.9.
2. Let Gradle sync (internet needed for dependencies, including JitPack).
3. Run on a physical arm64-v8a phone (x86 emulators are not supported).
4. First launch: tap **Download voice model** once, then generate.

## Honest status
This project was written and API-checked against official docs but **not compiled in the authoring environment** (no Android SDK / network there). Please build it and report any compile error text so it can be fixed quickly.
