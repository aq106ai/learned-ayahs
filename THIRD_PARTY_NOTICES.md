# Third-Party Notices

Learned Ayahs' **source code** is MIT-licensed (see [LICENSE](LICENSE)). The project also bundles
or downloads data, audio and fonts made by others. Those remain under their owners' terms, which
are summarised below with links to the originals. If you redistribute the app or its assets,
please check the current terms at each source.

If you are a rights holder and something here is attributed incorrectly or should not be
included, please [open an issue](https://github.com/aq106ai/learned-ayahs/issues) and it will be
corrected promptly.

## Bundled in the repository

| What | Where | Source | Terms |
|---|---|---|---|
| **Amiri Quran** Arabic font (mushaf style "Classical Amiri") | `android-app-quran-player/app/src/main/res/font/amiri_quran.ttf` (the web app serves the same file) | [The Amiri Project](https://github.com/aliftype/amiri), Khaled Hosny, release 1.003 | SIL Open Font License 1.1. Full text in [`OFL_amiri_quran.txt`](android-app-quran-player/app/src/main/assets/OFL_amiri_quran.txt) |
| **KFGQPC HAFS Uthmanic Script**, version 0.18, the font of the Madinah mushaf (mushaf style "Madinah King Fahd", the default) | `android-app-quran-player/app/src/main/res/font/kfgqpc_hafs.ttf` (the web app serves the same file) | © King Fahd Glorious Qur'an Printing Complex (KFGQPC), Madinah: [fonts.qurancomplex.gov.sa](https://fonts.qurancomplex.gov.sa/), "Hafs Narration" | **Not an open licence.** Free to use, copy and distribute, also commercially, but it may not be modified, sold, or credited to anyone else. Shipped byte for byte as published. The licence inside the file is in [`KFGQPC_hafs_licence.txt`](android-app-quran-player/app/src/main/assets/KFGQPC_hafs_licence.txt); see also "Usage Rights" on the Complex's page |
| **Scheherazade New** Arabic font | `android-app-quran-player/app/src/main/res/font/scheherazade_new.ttf` | [SIL International](https://software.sil.org/scheherazade/) | SIL Open Font License 1.1. Full text in [`OFL_scheherazade_new.txt`](android-app-quran-player/app/src/main/assets/OFL_scheherazade_new.txt) |
| Qur'an text (Uthmani script, word by word, all 6236 ayahs) | `android-app-quran-player/app/src/main/assets/quran_text.json` | [Quran.com](https://quran.com/) API (`api.qurancdn.com`), with three slips corrected after the King Fahd Complex's text (`.setup/fix_quran_text.py`) | See Quran.com's terms |
| English word-by-word translation | `android-app-quran-player/app/src/main/assets/word_translations.json` | [Quran.com](https://quran.com/) API | See Quran.com's terms |
| English translation (Saheeh International), shown in the player and in shared videos | `android-app-quran-player/app/src/main/assets/translation_en_saheeh.json` | [Tanzil.net](https://tanzil.net/trans/en.sahih), via the [`quran-json`](https://www.npmjs.com/package/quran-json) package. Written by Umm Muhammad (Saheeh International) | Tanzil: verbatim, with the source cited, for non-commercial use |
| Nature photos for video and player backgrounds (45, downloaded when used) | `backgrounds/nature/` | [Wikimedia Commons](https://commons.wikimedia.org/), each listed with its photographer and source in [`backgrounds/nature/CREDITS.md`](backgrounds/nature/CREDITS.md) | CC0 1.0 (no rights reserved) |
| Background theme for each ayah, for shared videos | `android-app-quran-player/app/src/main/assets/video_themes.json` | Derived by `.setup/make_video_themes.py` from the translation above | Theme numbers only; no text |
| Per-word timing segments for each reciter | `android-app-quran-player/app/src/main/assets/word_timings_*.json` | [QUL, Quranic Universal Library](https://qul.tarteel.ai/) by Tarteel, cleaned and validated by `.setup/make_timings.py` | See QUL's terms |
| **mp4-muxer** 5.2.1 and **webm-muxer** 5.1.3 (writing the web app's video files) | `web-app/static/js/lib/mp4-muxer.mjs`, `webm-muxer.mjs` | [Vanilagy/mp4-muxer](https://github.com/Vanilagy/mp4-muxer), [Vanilagy/webm-muxer](https://github.com/Vanilagy/webm-muxer) | MIT License |
| **Tilawa** (`@tilawa/core` 2.5.1), the listening engine of Recite & review in both apps (Android packages these web files at build time) | `web-app/static/js/lib/recite/tilawa.js` | [yazinsai/tilawa](https://github.com/yazinsai/tilawa) | MIT License. Full text and the project's own notices in [`LICENSES.txt`](web-app/static/js/lib/recite/LICENSES.txt) |
| **ONNX Runtime Web** 1.30.0, which runs it | `web-app/static/js/lib/recite/tilawa.js`, `ort-wasm-simd-threaded.wasm` | [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime) | MIT License, in the same `LICENSES.txt` |
| The expected sounds of every ayah, which it is compared with | `web-app/static/js/lib/recite/ref-v3.json` | From Tilawa. Derived from the [Tanzil](https://tanzil.net/) Uthmani text (© Tanzil Project) with [quran-transcript](https://github.com/obadx/quran-transcript) 0.6.4 | Tanzil: verbatim, with the source cited. quran-transcript: MIT License |
| Short recitation clips for automated tests (16 kHz WAV) | `android-app-quran-player/app/src/androidTest/assets/recitation/` | Derived from [EveryAyah.com](https://everyayah.com/) recordings by Maher Al Muaiqly, Abdurrahman As-Sudais and Saud Ash-Shuraym. One clip is spliced to contain a deliberate mistake for testing | Used only by the test suite. Not shipped in the app |

## Downloaded at runtime (not bundled)

| What | Source |
|---|---|
| Ayah recitation MP3s (Maher Al Muaiqly, Abdul Basit, Al-Husary, As-Sudais, Ash-Shuraym) | [EveryAyah.com](https://everyayah.com/data/) |
| A'udhu billah and Bismillah clips | [EveryAyah.com](https://everyayah.com/data/) |
| Isolated word pronunciation MP3s | [Quran.com](https://quran.com/) word audio CDN (`audio.qurancdn.com/wbw`) |
| Web player only: ayah text and word timings | Quran.com API and QUL API |
| Tilawa's v3 listening model (`tilawa-v3-lite-c16-l256-int8`; on computers the web app uses `tilawa-v3-full-c16-l256-int8`), once the student has agreed to the download | [Tilawa's `models-v3` release](https://github.com/yazinsai/tilawa/releases/tag/models-v3), of which this repository's `recite-models-v3` release and the web app's server and static export carry an unchanged copy. MIT License. See [below](#recite--review-what-its-model-was-trained-on) |
| Translations other than Saheeh International, word meanings in other languages, and tafsir — only the ones the user chooses, fetched by their device and kept on it | [Quran.com](https://quran.com/) API (`api.quran.com/api/v4`). No licence is published per edition; each is credited by name and source where it is shown. Listed in `android-app-quran-player/app/src/main/assets/content_catalog.json` |

## Recite & review: what its model was trained on

Tilawa's v3 models are released under the MIT License. Tilawa credits these sources for them:

- `tarteel-ai/tlog`, by [Tarteel](https://tarteel.ai/), under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/);
- `Salama1429/tarteel-ai-everyayah-Quran`, `azizbekphd/ikhlas_recitations`,
  `obadx/muaalem-annotated-v3`, `obadx/qdat` and `sobolev210/quran-recitation-errors`, under the
  MIT License;
- `fawazahmed0/quran-audio`, under CC0 1.0;
- `rabah2026/Quran-Ayah-Corpus` and `zaibihassan/Quranic-Recitation-Data`, under the Apache
  License 2.0;
- recordings by consenting contributors to tilawa.dev.

The model's architecture and export follow [k2-fsa icefall](https://github.com/k2-fsa/icefall)
(Apache License 2.0). Its reference text comes from [Tanzil](https://tanzil.net/).

## QR code generation

The web app bundles Kazuhiko Arase's QR Code Generator for JavaScript in
`web-app/static/js/lib/qrcode.js`, under the MIT license (copyright notice retained in the file).
Android uses ZXing Core 3.5.3 under Apache License 2.0 for the same end card. Both cards carry two
codes: the Play Store listing and the web app.

## Software dependencies

The Android app is built with open-source libraries resolved by Gradle, including AndroidX,
Jetpack Compose, Media3 (ExoPlayer), Kotlin coroutines, and for tests JUnit, Robolectric and
Espresso. These are mostly under the Apache License 2.0; JUnit 4 is under the Eclipse Public
License 1.0 and Robolectric under the MIT License. See `android-app-quran-player/app/build.gradle.kts` for the exact list and
versions.

The Gradle wrapper (`gradlew`, `gradle/wrapper/`) is part of [Gradle](https://gradle.org/) and
is under the Apache License 2.0.
