# How to read the diagnostics file

Open **Settings → Voice (VoiceFlow) → Diagnostics → Share diagnostics** after each test.
The file has a header (device, app version, Android, ABIs, cores) and then one line per event:

```
10:01:02.101  audio: captured  ms=3200 samples=51200 rate=16000 peak=0.42
10:01:03.050  transcribe: done  engine=sherpa ms=949 chars=42
10:01:03.060  insert  ok chars=42
```

Every line starts with a **timestamp**. `app start` appears once per app launch — that is how you
know the journal survived.

## Read it in this order

| What you see | What it means | What I look at next |
| --- | --- | --- |
| **No `app start` line at all** | the journal never started, or it is not persisting | startup path: where `init` is called, whether `filesDir` is writable |
| `app start` present, **no `audio:` line** | recording never produced audio | microphone permission, `AudioRecord` start, permission dialog |
| `audio: captured` present, **no `transcribe:` line** | audio exists but the engine was never reached | engine selection, JNI load, model availability |
| `transcribe: start` with **no `done`/`error`** | the engine stalled | model size, thread count, the 120 s timeout |
| `transcribe: done` present, **no `insert` line** | transcription worked, insertion never ran | panel state, whether the user tapped Insert, coroutine lifecycle |
| `insert refused by field` | the field rejected the text | `InputConnection.commitText` behaviour in that app |
| `insert: no binding` | the keyboard service never bound the inserter | service lifecycle, `VoiceFlowHost.bind` |
| `insert: no input connection` | there was no focused field at that moment | focus, app switching |
| `insert ok` but the **wrong text** | insertion worked; the text is wrong | transcription accuracy or the enhancement step |

## The five pipeline stages

| Event | Stage |
| --- | --- |
| `record:` | microphone permission and capture start |
| `audio:` | the recording that reached the engine — length, samples, rate, peak level |
| `transcribe:` | engine start, finish, timeout or error |
| `enhance:` | mode, exact flag, whether AI ran, whether the text changed |
| `insert` | result of the insertion into the field |

## What the file never contains

No audio, no transcript text, no API keys. Only timings, counts, engine and model names, and error
messages.
