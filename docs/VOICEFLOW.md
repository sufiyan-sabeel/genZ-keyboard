# GenZ VoiceFlow

Voice dictation inside the keyboard: record, transcribe, optionally clean up, check the text, insert it.

## What runs where

| Engine | Where the audio goes | Needs internet | Needs a key |
| --- | --- | --- | --- |
| **System** (`VoiceEngineKind.SYSTEM`) | wherever the phone's speech service sends it — Google's service is usually remote | usually | no |
| **On device** (`LOCAL`) | nowhere: `whisper.cpp` runs on the phone | no, after the model is downloaded | no |
| **Cloud** (`CLOUD`) | the OpenAI-compatible endpoint whose key you configured | yes | yes |

The panel always prints which of the three is active. Nothing is recorded until the microphone is
tapped, and nothing is uploaded unless the cloud engine is the one selected.

## Flow

```
mic tap
  └─ AudioCapture          16 kHz mono PCM16, RMS per 100 ms for the waveform
      └─ SpeechEngine      WhisperEngine (JNI) | CloudSpeechEngine (multipart WAV)
          └─ VoiceFlowCleanup   OFF | LocalSpeechClean | AiFix(DICTATION) with local fallback
              └─ VoiceCommands  trailing command detection ("…, new line")
                  └─ result screen → insert / retry / copy / show original
```

## Files

| File | Role |
| --- | --- |
| `voiceflow/VoiceFlowConfig.kt` | engine choice, clean-up mode, commands, own SharedPreferences file |
| `voiceflow/SpeechAudio.kt` | PCM container + WAV writer (file or stream) |
| `voiceflow/AudioCapture.kt` | `AudioRecord` loop, level + duration, 5-minute cap, no leaks |
| `voiceflow/SpeechEngine.kt` | engine interface + `VoiceFlowException` kinds |
| `voiceflow/WhisperEngine.kt` | JNI wrapper, model loaded once, released explicitly |
| `voiceflow/CloudSpeechEngine.kt` | `POST {base}/audio/transcriptions`, user key, cancellable |
| `voiceflow/WhisperModelManager.kt` | catalogue, download to `.part`, size + SHA-256 check, delete |
| `voiceflow/VoiceFlowCleanup.kt` | clean-up pipeline with an honest fallback |
| `voiceflow/VoiceCommands.kt` | command parsing (pure Kotlin, unit-tested) |
| `voiceflow/VoiceFlowController.kt` | the state machine and all Compose state |
| `voiceflow/VoiceFlowPanel.kt` | record / processing / result UI |
| `voiceflow/VoiceFlowSettingsSection.kt` | settings section |
| `app/src/main/cpp/` | CMake + JNI bridge + vendored `whisper.cpp` v1.7.4 |

The keyboard service owns the controller and gives it two callbacks — `insertText` and
`runCommand` — so every write into the text field still happens in one place
(`ComposeKeyboardService.insertDictated` / `runVoiceCommand`).

## Models

| Model | Size | SHA-256 (pinned) |
| --- | --- | --- |
| tiny | 32,152,673 B | `818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7` |
| base | 59,707,625 B | `422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898` |
| small | 190,085,487 B | `ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb` |

Downloads go to `filesDir/whisper/`, first as `.part`, and are only renamed after the size and hash
match. A failed or interrupted download therefore never looks installed.

## Building the native part

`app/build.gradle.kts` enables the native module by default and needs **NDK 27.0.12077973**
(Android Studio offers to install it on the first sync). To build without it:

```
./gradlew :app:assembleStandardDebug -PnoWhisperNative=true
```

In that build the on-device engine reports that the native library is missing instead of pretending
to work; the system and cloud engines are unaffected.

## Privacy

- `RECORD_AUDIO` is requested through the keyboard's existing permission flow, never silently.
- The recording is held in memory as PCM and never written to disk.
- Cloud upload happens only with the cloud engine selected, and the panel says so before recording.
- Transcripts are not logged. `keepHistory` is off by default.
- API keys are the ones already stored encrypted for the AI features; there is no second key store.
