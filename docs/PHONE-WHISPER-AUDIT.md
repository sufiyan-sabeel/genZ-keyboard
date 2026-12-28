# Phone Whisper audit — STT engine for GenZ VoiceFlow

Audit of `https://github.com/kafkasl/phone-whisper` (Apache-2.0) done before any code was copied or
linked, as required.

## What the project actually is

| Question | Finding |
| --- | --- |
| Licence | **Apache License 2.0** (`LICENSE` at repo root) |
| Local engine | **sherpa-onnx**, not whisper.cpp — bindings under `com/k2fsa/sherpa/onnx/`, `System.loadLibrary("sherpa-onnx-jni")` |
| Cloud engine | WebSocket streaming to ElevenLabs Scribe / Gemini Live, plus OpenAI-compatible chat for clean-up |
| App shape | A **standalone accessibility-service app** with a floating button, not a keyboard |
| Kotlin files | 17 (6 of them are vendored sherpa-onnx bindings) |
| Native libraries | **Not in the repository** — `app/src/main/jniLibs/` is in `.gitignore` |
| ABI support | `abiFilters += "arm64-v8a"` only |

Because it is an accessibility service, its text-insertion path is **not reusable** for a keyboard.
GenZ is an IME, so VoiceFlow keeps inserting through its own `InputConnection`. What is reusable is
the STT stack: sherpa-onnx bindings, model catalogue, download/extract flow, and the recognition call.

## Native dependency: where the libraries come from

`System.loadLibrary("sherpa-onnx-jni")` needs `libsherpa-onnx-jni.so` and `libonnxruntime.so`, and
phone-whisper does not ship them. Sourced instead from the official sherpa-onnx release:

- Asset: `sherpa-onnx-v2.0.4-android.tar.bz2` (53.2 MB) from `github.com/k2-fsa/sherpa-onnx/releases`
- Contents: `jniLibs/{arm64-v8a, armeabi-v7a, x86, x86_64}/` each with
  `libsherpa-onnx-jni.so`, `libonnxruntime.so`, `libsherpa-onnx-c-api.so`, `libsherpa-onnx-cxx-api.so`
- Size per ABI: **arm64-v8a 35.5 MB**, **armeabi-v7a 24.8 MB**

Only `arm64-v8a` and `armeabi-v7a` are taken (the two ABIs GenZ ships for phones); x86 and x86_64
sherpa libraries would add ~60 MB for emulators only.

### Version matching

phone-whisper vendors an **older** copy of the sherpa-onnx Kotlin API. Diffing its
`OfflineRecognizer.kt` against the official v2.0.4 file shows the official one adds
`OfflineRecognizerResult.words`, `qnnConfig` on the transducer config, `createStream(hotwords)` and
four model-config classes. Mixing old bindings with a new `.so` risks `UnsatisfiedLinkError` at
runtime, so the **matched v2.0.4 bindings and v2.0.4 libraries** are used together, and the
integration code is written against that API.

## Model catalogue — verified sizes

Sizes measured with HTTP `HEAD` against
`github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/`, not copied from documentation.

| Model | Archive | Download | Languages (per upstream) | Note |
| --- | --- | --- | --- | --- |
| Moonshine Tiny | `sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27` | **28 MB** | English | best first download on a 6 GB phone |
| Parakeet 110M | `sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8` | **99 MB** | English | phone-whisper lists 100 MB |
| Moonshine Base | `sherpa-onnx-moonshine-base-en-quantized-2026-02-27` | **106 MB** | English | phone-whisper's default for English |
| Whisper Base | `sherpa-onnx-whisper-base` | **197 MB** | multilingual | named in the brief, not in phone-whisper's catalogue |
| Parakeet 0.6B v3 | `sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8` | **464 MB** | English, Spanish | |
| Whisper Turbo | `sherpa-onnx-whisper-turbo` | **537 MB** | English, Spanish, Catalan | phone-whisper's recommended model |

Discrepancy to note: the brief names *Whisper Base* and *Moonshine Tiny*; phone-whisper's own
catalogue ships *Whisper Turbo* and *Moonshine Base*. Both sets exist upstream and are listed above.

Models are **downloaded by the user, never bundled**: they total over 1.4 GB and each carries its own
licence, which keeps them out of the APK and out of the app's licence surface.

## Licence position for GenZ

| Component | Licence | Handling |
| --- | --- | --- |
| phone-whisper code | Apache-2.0 | No files copied verbatim; the integration is written against the sherpa-onnx API. If any file is later copied, its Apache header must be kept. |
| sherpa-onnx | Apache-2.0 | Binaries redistributed → attribution in `NOTICE.md`. |
| ONNX Runtime | MIT | Binaries redistributed → attribution in `NOTICE.md`. |
| Model weights | per model (Parakeet/NeMo, Whisper, Moonshine) | Not redistributed by the app; downloaded at the user's request. |

Apache-2.0 and MIT are both F-Droid compatible. The `fdroid` flavour's dependency policy check does
not see jniLibs, so the attribution has to be manual — hence the `NOTICE.md` entry.

## Integration design for GenZ VoiceFlow

VoiceFlow already has a `SpeechEngine` interface (`transcribe(audio, languageTag, onProgress)`), so
sherpa becomes one more implementation:

```
voiceflow/
  SpeechEngine.kt          (existing interface — unchanged)
  SherpaEngine.kt          NEW: OfflineRecognizer + OfflineStream, model dir from SherpaModels
  SherpaModels.kt          NEW: catalogue, download (.tar.bz2), extract, verify, delete
  WhisperEngine.kt         (existing whisper.cpp engine — kept as an alternative)
```

- `VoiceEngineKind` gains `SHERPA`; it becomes the default for new installs because it is the
  priority engine, with `LOCAL` (whisper.cpp) and `CLOUD` still selectable.
- Audio path is unchanged: `AudioCapture` already produces 16 kHz mono PCM16, which is exactly what
  sherpa-onnx expects (`acceptWaveform(16000, floatArray)`).
- Model download needs `.tar.bz2` extraction. Android has no bzip2 API, so
  `org.apache.commons:commons-compress` (Apache-2.0, the same library phone-whisper uses) is added —
  pure Java, no native code, F-Droid safe.
- Memory: `WhisperModelManager.memoryCheck` logic is reused with the sherpa model sizes; the
  recommended first model on a 6 GB phone is **Moonshine Tiny (28 MB)**.
