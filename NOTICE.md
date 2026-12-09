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

On-device speech recognition is provided by **whisper.cpp**, © 2022–2024 Georgi Gerganov and
contributors, MIT License, vendored at version v1.7.4 (commit 8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9)
under `app/src/main/cpp/whisper.cpp/`. Its licence text is kept next to the sources as
`app/src/main/cpp/whisper.cpp/LICENSE`. The bundled `ggml` tensor library inside that directory is
part of the same MIT-licensed project.

A per-component table with licences, and a statement of what was *not* reused (the OpenWhispr
repositories were not used as a source), is kept in [docs/OPEN-SOURCE.md](docs/OPEN-SOURCE.md).

The speech **models** are not bundled with the app. They are downloaded by the user from
`huggingface.co/ggerganov/whisper.cpp` and are covered by the licence of that repository; the app
verifies size and SHA-256 before installing them. `OpenAI Whisper` model weights were released by
OpenAI under the MIT License.
