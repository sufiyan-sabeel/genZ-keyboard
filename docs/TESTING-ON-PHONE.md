# Testing beta 3 on the phone — no computer needed

Everything here happens on the Vivo Y31 5G. No ADB, no cables.

## 0. Install

Open this link **while signed in to GitHub** on the phone:

`Releases → v1.1.0-beta.3 (Draft) → GenZ-Keyboard-1.1.0-beta.3-arm64-v8a.apk`

It is a **draft**, so only you can see it. Tap the APK, allow "install unknown apps" if asked.

The package is `com.genz.keyboard.beta3` — it installs **next to** beta 1, beta 2 and your normal
keyboard. Nothing is removed, no data is touched.

## 1. Baseline — do this first

- [ ] Settings → System → Languages & input → On-screen keyboard → enable **GenZ Keyboard (beta3)**
- [ ] Open any text field, switch to it, type a few words
- [ ] Switch language, open emoji, open clipboard, change a theme

If anything here is wrong, stop — that is a keyboard regression, not a VoiceFlow issue.

## 2. Moonshine (the engine that worked)

- [ ] Settings → **Voice (VoiceFlow)** → Engine → **sherpa-onnx** → Model → **Moonshine Tiny** → Download
- [ ] Open WhatsApp (or any text field), tap the keyboard mic, say one clear sentence, stop
- [ ] **The text should appear in the field by itself** — no copy, no paste

This is the fix being tested. If it still needs pasting, that tells me the cause is elsewhere.

## 3. Whisper

- [ ] Engine → **whisper.cpp** → Model → **Tiny** → Download
- [ ] Dictate the same sentence
- [ ] Note: how long until text appears, or whether it hangs

Whisper is **not** claimed as fixed. This test is to see whether the new decoder settings help.

## 4. Collect diagnostics — this replaces ADB

After a test, in the same settings page:

- [ ] Scroll to **Diagnostics**
- [ ] Tap **Share diagnostics**
- [ ] Send the file to yourself (Gmail, WhatsApp to yourself, or Drive)

The file contains: app version, Android version, phone model, ABIs, core count, then one line per
event — engine, model, audio length, transcription time in ms, whether insertion succeeded, and any
error with its class name. **No audio and no transcript text.**

If the keyboard crashes and closes, reopen it, go straight to that screen and share — the journal is
kept in memory and survives until the app process is killed.

## 5. Send back

- The diagnostics file (from step 4)
- Which step failed, and what you saw
- For each engine: roughly how many seconds of speech, and how many seconds until text appeared

## What the diagnostics file tells me

| Line | Meaning |
| --- | --- |
| `transcribe: start engine=… model=… seconds=…` | what was sent to the engine |
| `transcribe: done engine=… ms=… chars=…` | it finished, and how long it took |
| `transcribe: timeout` | it hit the 120 s limit |
| `transcribe: error …Exception: …` | the engine threw; the class name points at the cause |
| `insert ok chars=…` | the text reached the field |
| `insert refused by field` | the field rejected it — the case that broke beta 2 |
