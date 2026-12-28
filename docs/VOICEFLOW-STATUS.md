# VoiceFlow — feature status

Honest status of every VoiceFlow feature. Three levels are used, and they are not interchangeable:

- **CI-verified** — compiles and passes automated tests on GitHub Actions.
- **Logic-verified** — the decision logic was executed outside the app (unit test or standalone run).
- **Device-verified** — actually exercised on Android hardware.

Nothing in this branch is **device-verified** yet. That is what the Vivo Y31 5G test pass
(`docs/DEVICE-TEST-PLAN.md`) is for.

| # | Feature | Implementation | Tests | Device |
| --- | --- | --- | --- | --- |
| 1 | Voice commands | `VoiceCommands.kt`, `ComposeKeyboardService.runVoiceCommand` | 8 unit tests, CI-verified | ☐ |
| 2 | Voice history | `VoiceHistoryCodec`, `VoiceFlowPrefs.history`, `VoiceFlowPanel.HistoryBody` | 8 unit tests, logic-verified | ☐ |
| 3 | Memory management | `WhisperModelManager.memoryCheck/storageCheck`, `WhisperEngine` OOM handling | 6 unit tests, CI-verified | ☐ |
| 4 | Native whisper | `app/src/main/cpp/`, `WhisperEngine`, `WhisperNative` | 4 ABIs built; host inference in CI | ☐ |
| 5 | SHA-256 models | `WhisperModelManager.download` (resume + verify) | catalogue constants in unit tests; real download in CI | ☐ |
| 6 | Cancellation | `whisper_jni.cpp` abort callback, `WhisperEngine.cancel` | compiled + inference re-run in CI | ☐ |
| 7 | Error handling | `AudioCapture`, `CloudSpeechEngine`, `CloudFailureRules` | 5 unit tests, CI-verified | ☐ |
| 8 | Draft persistence | `VoiceFlowPrefs.saveDraft/readDraft`, `VoiceFlowController` | not unit-tested | ☐ |
| 9 | Credential handling | existing `SecretBox`; removal action in voice settings | not unit-tested | ☐ |
| 10 | Test APK | `-PabiSplit=arm64-v8a` artifact in CI | built and inspected | ☐ |

## Notes per feature

**1. Voice commands.** Parsed in `VoiceCommands.detect` from the *cleaned* transcript, then executed
through `InputConnection` in `ComposeKeyboardService.runVoiceCommand`. Command words are removed from
the text before insertion. A command only fires when it stands alone — the whole utterance, or the
clause after a comma or full stop — so "put a full stop at the end" is typed literally.

**2. Voice history.** Off by default. When enabled, the last 20 transcripts are stored in the app's
own `SharedPreferences` (`genz_voiceflow`), base64 per line so multi-line transcripts survive.
Disabling the setting clears the stored history. Only text is stored — audio is never written to
disk anywhere in VoiceFlow.

**3. Memory.** `requiredBytesFor(size) = size + size/2 + 256 MiB`. Checked against
`ActivityManager.MemoryInfo.availMem` and `lowMemory` before the model loads, and free space is
checked before a download. `OutOfMemoryError` around native init and inference is caught; the model
is released and the keyboard keeps working.

**4. Native whisper.** whisper.cpp v1.7.4 vendored under `app/src/main/cpp/whisper.cpp`. Four ABIs
built by the NDK in CI. The exported symbols match the Kotlin declarations. Real inference has been
executed only on a host JVM (see the Whisper native smoke test workflow) — that proves the bridge and
the model, not the Android build.

**5. Models.** Sizes and SHA-256 are pinned in `WhisperModelManager.CATALOG` and were computed from
the real files. Downloads go to `.part`, resume with an HTTP `Range` request when the server allows
it, and are renamed only after the size and hash match. A model that fails verification is deleted,
not used.

**6. Cancellation.** `whisper_full` gets an abort callback; `cancel()` sets the flag, so inference
stops between audio chunks instead of running to completion. A cancelled result never reaches the
text field: `insert()` refuses when a job is still active or the phase is not `RESULT`.

**7. Errors.** Mic permission, mic busy, short recording, missing model, insufficient memory, network
timeout, and HTTP 401/403/404/429/5xx each produce their own message with a next step. The cloud
engine never runs unless it is the selected engine.

**8. Draft persistence.** The result screen's text is written to preferences as it is edited and
restored when the keyboard process restarts. It is cleared on insert and on reset, so text cannot be
inserted twice.

**9. Credentials.** Cloud transcription reuses the AI keys, which are already stored through
`SecretBox` (Android Keystore AES-GCM). No key is logged or hardcoded. The voice settings can delete
the saved key.

**10. Test APK.** `-PabiSplit=arm64-v8a` produces `app-standard-arm64-v8a-debug.apk` (package
`com.genz.keyboard.debug`, versionCode 2). The production package `com.genz.keyboard` is untouched by
the debug build.
