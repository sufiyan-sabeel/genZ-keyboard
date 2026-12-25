# Device test plan — VoiceFlow sprint build

Build: `com.genz.keyboard.beta3`, versionCode 15, commit `9a980a4`, CI run **51744227709**.
APK: `GenZ-Keyboard-1.1.0-beta.3-arm64-v8a.apk`, SHA-256
`8fc72a97a5939b79963b0e1bd2cf0d342706b77bf53a6fc4535607b51f2cf960`.

**Uninstall the previous beta.3 first** — every CI run signs with a new debug key, so this APK will
not install over the old one. The package name is the same, so beta 1, beta 2 and production stay
untouched.

## Before you start

1. Settings → Voice (VoiceFlow) → **Diagnostics → Share diagnostics** right after install.
   The file must contain an `app start` line — if it is empty, the journal fix did not land.
2. Enable the keyboard: Settings → System → Languages & input → GenZ Keyboard (beta3).

## The three tests to do first

Do these in order. After each one, go straight to **Diagnostics → Share diagnostics** and keep the file.

### Test 1 — one English sentence

1. Settings → Voice (VoiceFlow) → Engine → **sherpa-onnx**
2. Model → **Moonshine Tiny** → **Download** (30 MB, wait for it to finish)
3. Open WhatsApp (or any text field) and tap the keyboard microphone
4. Say one clear sentence: *"Hello, this is a test of the keyboard."*
5. Tap **Stop**, wait for the transcript, then tap **Insert**
6. Go to Diagnostics → **Share diagnostics**

**What should happen:** the text appears in the WhatsApp field by itself — no copy, no paste.

**In the file look for:** `audio: captured` → `transcribe: done` → `insert ok`

### Test 2 — exact wording

1. Settings → Voice (VoiceFlow) → turn on **Exact wording**
2. Dictate the same sentence but say *"um"* in the middle
3. Insert it
4. Share diagnostics again

**What should happen:** the word "um" is still there. Nothing was cleaned up.

**In the file look for:** `enhance: done … exact=true ai=false changed=false`

### Test 3 — AI cleanup

1. Turn **Exact wording** off
2. Mode → **AI: grammar** (this needs an AI key already saved in the app)
3. Dictate the sentence with *"um"* again
4. Insert it
5. Share diagnostics again

**What should happen:** the "um" is gone and the sentence reads properly. The original transcript
is still shown above the cleaned text.

**In the file look for:** `enhance: done … ai=true changed=true`

If any of these three fails, stop there and send the file — I do not need the remaining seven tests
to find the cause.

## The remaining seven tests

| # | Test | What to do | What the journal should show |
| --- | --- | --- | --- |
| 4 | Hinglish dictation | say "kal meeting hai yaar", Insert | same chain; note the chars count |
| 5 | Offline | airplane mode on, Moonshine dictation | chain completes with no network |
| 6 | Permission denied | Settings → Apps → GenZ Keyboard (beta3) → Permissions → deny Microphone, then dictate | `record: denied  mic permission missing` |
| 7 | App switching | start dictation, press Home, return | no crash; journal shows where it stopped |
| 8 | Multiple fields | insert into WhatsApp, Chrome address bar, Notes | `insert ok` in each; no duplicate text |
| 9 | Cancellation | start, then Cancel | no `insert` line for that run |
| 10 | Recovery | after a failed run, dictate again | a fresh `transcribe: start` and a successful `insert ok` |

## What each event means

| Event | Meaning |
| --- | --- |
| `record: denied` | microphone permission was missing |
| `audio: captured ms=… samples=… rate=… peak=…` | the recording that reached the engine |
| `transcribe: start engine=… model=… seconds=…` | what was sent to the engine |
| `transcribe: done engine=… ms=… chars=…` | it finished, and how long it took |
| `transcribe: timeout` / `transcribe: error …` | it failed; the class name points at why |
| `enhance: done mode=… exact=… ai=… changed=…` | what the enhancer did |
| `insert ok chars=…` | text reached the field |
| `insert refused by field` | the field rejected it |
| `insert: no binding` | the keyboard service never bound the inserter |
| `insert: no input connection` | there was no focused field at that moment |

## Sending the files

Send the diagnostics file (Share diagnostics → Gmail/WhatsApp to yourself) for tests 1, 3, 6, 9 at
least. That covers the main pipeline, exact mode, permission denial and cancellation.
