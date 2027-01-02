# Notices

GenZ Keyboard is maintained by **Umaiz Sufiyan** ([@sufiyan-sabeel](https://github.com/sufiyan-sabeel)).

## Licence of the codebase

GenZ Keyboard is distributed under the MIT License — see [LICENSE](LICENSE).

This codebase derives from an earlier MIT-licensed open-source Android keyboard. The MIT
License requires that the original copyright notice be retained, so it is reproduced in full
in [LICENSE](LICENSE) together with this project's own copyright line. That notice is a legal
requirement, not a credit line: it must stay for as long as this code is distributed.

## Anime theme artwork

The ten illustrations under `app/src/main/assets/anime/` were supplied by the project owner.
They are **not** covered by the MIT License in `LICENSE`, which applies to the source code only.
They depict characters and styles owned by third parties, and two of them carry the signature of
another artist. Redistribution of the app therefore carries a rights question that the project
owner is responsible for resolving. Replacing the files under the same names changes the themes
with no code changes.

## Third-party assets bundled in the app

These are separate works, included under their own licences, which require the attribution
below to be kept.

| Asset | Source | Licence |
| --- | --- | --- |
| Twemoji | Twitter / jdecked | CC-BY 4.0 |
| Noto Emoji, Blobmoji | Google | Apache 2.0 |
| OpenMoji | HfG Schwäbisch Gmünd | CC BY-SA 4.0 |
| Emoji names | Unicode CLDR | Unicode License |
| Pixelify Sans font | SIL OFL 1.1 — full text in `licenses/SIL-OFL-1.1.txt` |
| Pinyin data | mozillazg/pinyin-data, OpenCC | MIT / Apache 2.0 |
| Word frequencies | hermitdave/FrequencyWords | MIT |
| Russian word pairs | Google Books Ngram Viewer | CC BY 3.0 |
| English word pairs | Peter Norvig, count_1w / count_2w | as published |

## Third-party libraries

Jetpack Compose, AndroidX, Material 3, Coil, Rhino (Mozilla), the Anthropic Java SDK and ML Kit
are used under their respective licences (Apache 2.0, MPL 2.0 and commercial terms as
applicable). Their licence texts ship inside the APK metadata where the library provides them.


## whisper.cpp (GenZ VoiceFlow)

On-device speech recognition uses **whisper.cpp**, © 2022–2024 Georgi Gerganov and contributors,
MIT License, vendored at v1.7.4 (commit 8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9) under
`app/src/main/cpp/whisper.cpp/`. The licence text is kept next to the sources as
`app/src/main/cpp/whisper.cpp/LICENSE`. The bundled `ggml` library is part of the same project.

Speech models are **not** bundled: the user downloads them from `huggingface.co/ggerganov/whisper.cpp`
and the app verifies size and SHA-256 before use.

A per-component table is in `docs/OPEN-SOURCE.md`.


## sherpa-onnx and ONNX Runtime (VoiceFlow, sherpa engine)

The optional on-device engine uses **sherpa-onnx** (Apache License 2.0,
https://github.com/k2-fsa/sherpa-onnx) — the same engine the Phone Whisper project uses. Its Android
binaries are redistributed unmodified from the official release
`sherpa-onnx-v2.0.4-android.tar.bz2` under `app/src/main/jniLibs/{arm64-v8a, armeabi-v7a}/`:

- `libsherpa-onnx-jni.so` — Apache-2.0
- `libonnxruntime.so` — ONNX Runtime, MIT License

The Kotlin bindings under `app/src/main/java/com/k2fsa/sherpa/onnx/` are the official v2.0.4
`sherpa-onnx/kotlin-api` files, Apache-2.0, kept as published.

Model archives are **not** bundled: the user downloads them from the sherpa-onnx release page, and
each model keeps its own licence inside its directory (`LICENSE` is extracted next to the weights).
