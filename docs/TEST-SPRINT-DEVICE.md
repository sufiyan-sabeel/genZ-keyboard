# Device test plan — VoiceFlow sprint build

Build: `com.genz.keyboard.beta3`, versionCode 15, from commit `820d624`, CI run 51725365671.
Install it over the beta.3 you already have (same package, same key? see the note below).

## Before you start

1. Settings → Voice (VoiceFlow) → **Diagnostics → Share diagnostics** right after install.
   The file must contain an `app start` line — if it is empty, the journal fix did not land.
2. Enable the keyboard: Settings → System → Languages & input → GenZ Keyboard (beta3).

## The ten manual tests

For each: do the action, then **share diagnostics again** and keep the file. The event names below
are what I look for.

| # | Test | What to do | What the journal should show |
| --- | --- | --- | --- |
| 1 | Normal English dictation | sherpa-onnx + Moonshine Tiny, say one sentence, Insert | `audio: captured` → `transcribe: done` → `enhance: done` → `insert ok` |
| 2 | Hinglish dictation | say "kal meeting hai yaar", Insert | same chain; note the chars count |
| 3 | Exact wording | turn on Exact wording, dictate with an "um", Insert | `enhance: done mode=… exact=true ai=false changed=false` |
| 4 | AI cleanup | Exact wording off, mode = AI: grammar, Insert | `enhance: done ai=true changed=true` |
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
