# Open-source compliance — GenZ VoiceFlow

This document lists every third-party component that the VoiceFlow work adds, its licence, and
where the licence text lives. It also records what was **not** reused.

## Added by the VoiceFlow work

| Component | Version | Licence | Where | Notes |
| --- | --- | --- | --- | --- |
| whisper.cpp | v1.7.4 (commit `8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9`) | MIT | `app/src/main/cpp/whisper.cpp/` | Vendored source, built from source by the NDK. Licence text kept at `app/src/main/cpp/whisper.cpp/LICENSE`. |
| ggml (bundled inside whisper.cpp) | as shipped with v1.7.4 | MIT | `app/src/main/cpp/whisper.cpp/ggml/` | Part of the same project and licence. |
| Whisper model weights (ggml) | tiny / base / small, q5_1 | MIT (OpenAI Whisper weights) | **not bundled** | Downloaded by the user from `huggingface.co/ggerganov/whisper.cpp`; size and SHA-256 are pinned in `WhisperModelManager`. |

No new Maven, Gradle or Java dependency was introduced. The cloud engine uses
`java.net.HttpURLConnection` and `org.json` (both part of the Android platform), and the AI clean-up
reuses the app's existing provider stack.

## Attribution requirements

The MIT licence of whisper.cpp requires the copyright notice and permission notice to be included
in all copies or substantial portions of the Software. Both are satisfied by keeping
`app/src/main/cpp/whisper.cpp/LICENSE` in the repository and by the `NOTICE.md` section
"whisper.cpp (GenZ VoiceFlow)".

## What was not reused

**OpenWhispr** (both the desktop repository `OpenWhispr/openwhispr` and the Android-oriented
`EdiBianco/OpenWhispr`) was **not** cloned, copied, or used as a source of code in this work. The
implementation here is original and built on Android platform APIs plus whisper.cpp. No files,
assets, branding, UI, prompts or credentials from those repositories are present in this branch.

If that changes later, the licence of the reused project must be reviewed and its notice added
here before merging.

## Verification status of this document

- whisper.cpp licence file present and unmodified from upstream v1.7.4.
- Native libraries built from the vendored sources for arm64-v8a, armeabi-v7a, x86, x86_64.
- No proprietary dependency was added to the `fdroid` runtime classpath.
