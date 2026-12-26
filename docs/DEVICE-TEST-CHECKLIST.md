# GenZ VoiceFlow — device test plan (Vivo Y31 5G, Android 16, ARM64)

Build under test: `GenZ-Keyboard-1.1.0-beta.1-arm64-v8a.apk`, versionCode 13,
`1.1.0-beta.1-debug`, CI run 49330031016, commit `6952460`.

**Nothing in this file has been executed on hardware.** It is the plan, not a result.

## 0. Install — read this first

- [ ] **Uninstall the previous beta** (`com.genz.keyboard.debug`). Every CI run creates a fresh debug
      keystore, so this APK is signed with a different key (`6632c0a1…`) than the one you installed
      (`a7b4b674…`). Installing over it fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.
- [ ] Install the arm64 APK, open the app once.

Record for the report: phone model, Android build, free storage, free RAM at start.

## 1. Baseline — nothing must be broken

Do this **before** touching VoiceFlow, so a regression is unambiguous.

- [ ] Enable GenZ Keyboard, switch to it in a text field
- [ ] Type in English, then switch to Hindi, then Russian — layouts change, text appears
- [ ] Long-press for symbols, open the emoji panel, open the clipboard panel
- [ ] Change a theme; reopen the keyboard — the theme sticks
- [ ] Open Settings → Community, and Settings → Themes — both load
- [ ] Settings → Backup → export, then import
- [ ] Settings → About shows versionCode 13 / 1.1.0-beta.1

Any failure here stops the VoiceFlow test: note it and send it back.

## 2. VoiceFlow basics

- [ ] Settings → **Voice (VoiceFlow)** — **every label is English.** No Russian anywhere on this
      page, including Diagnostics
- [ ] Toggle GenZ VoiceFlow off, then on
- [ ] Tap the microphone row → allow → the row reads "Microphone allowed"

## 3. Engine A — whisper.cpp (Tiny, 32 MB)

- [ ] Engine → **whisper.cpp**, Model → **Tiny** → Download. Progress runs to 100%
- [ ] Diagnostics now reads: "whisper.cpp is loaded", "Model «Tiny» is in place", "Memory is
      sufficient", and "Ready to dictate"
- [ ] Turn on airplane mode
- [ ] In a text field, tap the keyboard mic → speak one clear English sentence → stop
- [ ] A transcript appears; edit one word; tap Insert
- [ ] **The edited text lands at the cursor**, not at the end

Record: seconds of audio, seconds to transcribe, word accuracy.

## 4. Engine B — sherpa-onnx (Moonshine Tiny, 30 MB)

- [ ] Engine → **sherpa-onnx**, Model → **Moonshine Tiny** → Download
- [ ] Diagnostics switches to sherpa rows — and **mentions whisper nowhere**
- [ ] Still in airplane mode, dictate the same sentence
- [ ] Compare accuracy and speed with whisper Tiny

## 5. sherpa-onnx — Parakeet 110M (99 MB)

- [ ] Download Parakeet, dictate again
- [ ] Note free RAM before and after (Settings → About phone)

## 6. Insertion, cursor, duplicates

- [ ] Place the cursor mid-sentence, dictate, insert — text lands at the cursor
- [ ] Dictate twice in a row — no duplicated text
- [ ] Try in WhatsApp, in Chrome's address bar, and in a Notes field
- [ ] In a **password field** — dictation must refuse (privacy rule), not insert

## 7. Cancellation and recovery

- [ ] Start recording, tap Cancel — returns to idle immediately
- [ ] Record ~20 s, stop, then cancel during "Transcribing…" — nothing is inserted
- [ ] Dictate again afterwards — still works
- [ ] Press Home mid-recording, return — no crash, keyboard still works

## 8. Engine switching and Auto

- [ ] Switch whisper → sherpa → Auto between dictations
- [ ] With both models installed, Auto picks sherpa (first in order)
- [ ] Delete the sherpa model, set Auto — falls back to whisper, and the panel says why
- [ ] Delete both models, set Auto — panel says "No model is downloaded"

## 9. Text enhancement (new)

- [ ] Mode → **Original** — the transcript is inserted exactly as recognised
- [ ] Mode → **On-device clean-up** — filler and doubled words removed, punctuation fixed.
      This runs with **no AI key** and **no network**
- [ ] Mode → **AI: grammar** with a key configured — text comes back corrected
- [ ] Try each tone: Neutral, Casual, Formal, Professional, Friendly, Concise — the wording changes
- [ ] Translation → **Hindi**, dictate English → the translation appears **next to** the original;
      the original is still there and editable
- [ ] Turn airplane mode on with AI mode selected — you get the on-device clean-up plus a note that
      AI did not answer. **The text is never lost and never blank**

## 10. Model deletion and redownload

- [ ] Delete Moonshine Tiny, download again — succeeds
- [ ] Start a download, enable airplane mode mid-way — an error appears, and the model is **not**
      shown as installed
- [ ] Restore the connection, download again — succeeds

## 11. Performance

- [ ] Time from tapping the mic to the first visible change (should feel instant)
- [ ] Time from stop to transcript, per engine and model
- [ ] Type continuously for a minute while a transcription runs — no lag, no dropped keys
- [ ] Watch battery in Settings → Battery for 10 minutes of dictation

## 12. Send back

For each failure: step number, what happened, screenshot, and
`adb logcat -s AndroidRuntime:E GenZWhisper:*` output if it crashed.

Also: free RAM per model, seconds audio vs seconds to transcribe per engine, and which engine was
more accurate for you.
