# GenZ Keyboard v1.1.0 — VoiceFlow Intelligence

## Highlights

- **GenZ VoiceFlow** — dictation that lives inside the keyboard: tap the microphone, speak, check
  the text, insert it.
- **On-device speech recognition** with whisper.cpp. Three models (tiny / base / small) download
  from inside settings, are verified by size and SHA-256, and run without any network connection.
- **Cloud dictation (optional)** through any OpenAI-compatible `/audio/transcriptions` endpoint
  using a key you already have. Never used unless you pick it.
- **Optional AI clean-up** — filler words, repetitions and self-corrections removed, punctuation
  and capitals added. Falls back to on-device clean-up when there is no key or no answer.
- **Result screen** with editable text, original/cleaned comparison, retry, copy and undo.
- **Voice commands** — "new line", "new paragraph", "full stop", "comma", "question mark",
  "delete sentence", "delete word", "select all", "undo", "clear". A command only fires when it
  stands on its own at the end of the utterance, so ordinary speech is not mangled.
- **Voice settings** — engine, model, clean-up mode, commands, history.

## Privacy

- The audio never leaves the phone in on-device mode, and the panel states which engine is active.
- Recordings stay in memory; nothing is written to disk.
- No new permissions, no analytics, no telemetry.

## Notes

- The system engine is unchanged: phones without a speech service still get the fallback window.
- Building the on-device engine needs NDK 27.0.12077973; `-PnoWhisperNative=true` builds without it.
- F-Droid flavour: the whisper.cpp sources are MIT and are built from source, so the `fdroid`
  flavour keeps the on-device engine.
