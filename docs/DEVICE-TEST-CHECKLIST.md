# GenZ VoiceFlow — device checklist (Vivo Y31 5G, Android 16, arm64)

Short pass over both STT engines. Tick each line, note the phone's free RAM where asked.

**Nothing below has been run on hardware yet.** The build passes 684 unit tests and CI builds all
ABIs, but no engine has transcribed real speech on a device.

## 0. Install

- [ ] Download `GenZ-Keyboard-1.1.0-beta.1-arm64-v8a.apk` from the CI run's `genz-keyboard-abi-apks`
      artifact
- [ ] Install it (it is `com.genz.keyboard.debug`, so it sits beside your normal keyboard)
- [ ] Open the app once

## 1. Microphone

- [ ] Settings → **Голос (VoiceFlow)** → tap the microphone row → allow
- [ ] The row now says "Микрофон разрешён"

## 2. sherpa-onnx — Moonshine Tiny (30 MB)

- [ ] Engine → **sherpa-onnx**; Model → **Moonshine Tiny** → **Скачать**
- [ ] Progress reaches 100%, the row changes to "Модель скачана"
- [ ] In a text field, tap the keyboard mic → speak one English sentence → **Готово**
- [ ] A transcript appears; edit one word; tap **Вставить**
- [ ] The edited text lands at the cursor

## 3. whisper.cpp — Tiny (32 MB)

- [ ] Engine → **whisper.cpp**; Model → **Tiny** → download
- [ ] Repeat the dictation above
- [ ] Record for the report: which engine was faster, which was more accurate

## 4. sherpa-onnx — Parakeet 110M (99 MB)

- [ ] Engine → sherpa-onnx; Model → **Parakeet 110M** → download
- [ ] Dictate again; note free RAM before and after (Settings → About phone → RAM)

## 5. Editing, insertion, cursor

- [ ] Put the cursor mid-sentence, dictate, insert — text lands at the cursor, not the end
- [ ] Dictate twice in a row — no duplicated text
- [ ] Try in WhatsApp and in a browser field

## 6. Cancellation

- [ ] Start recording, tap **Отмена** — returns to idle at once
- [ ] Record ~20 s, tap **Готово**, then cancel during "Распознаю…" — nothing is inserted
- [ ] Dictate again after cancelling — still works

## 7. Engine switching

- [ ] Switch sherpa → whisper → **Авто** between dictations
- [ ] With both models installed, **Авто** picks sherpa (it is first in the order)
- [ ] Delete the sherpa model, set **Авто** again — it falls back to whisper and the panel says so
- [ ] With no model installed at all, **Авто** shows "Ни одна модель не скачана"

## 8. Model deletion and redownload

- [ ] Delete Moonshine Tiny, download it again — succeeds
- [ ] Interrupt a download (airplane mode mid-download) — an error appears, and the model is **not**
      shown as installed
- [ ] Restore the connection, download again — succeeds

## 9. Integrity

- [ ] In `docs/SHERPA-MODEL-MANIFEST.md` note the SHA-256 of Moonshine Tiny
- [ ] (Optional, with adb) corrupt the downloaded archive before extraction and confirm the app
      refuses it with "Архив модели не совпал по SHA-256"

## 10. Report back

For each failure: the step number, what happened, and a screenshot. Also useful:

- Free RAM at the start of each model test
- Seconds of audio vs seconds to transcribe, per engine
- `adb logcat -s GenZWhisper:* AndroidRuntime:E` output around a crash
