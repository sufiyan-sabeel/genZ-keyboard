# VoiceFlow — phase tracker

Living status of the 12 phases from the repair brief. Nothing here is silently dropped: a phase is
either done, in progress, or blocked, with the reason written down.

Status words used strictly:

- **implemented** — code exists in the branch
- **compiled** — CI built it
- **unit-tested** — covered by JVM tests that pass
- **device-verified** — a human ran it on the Vivo Y31 5G and reported the result

A phase is only "done" at device-verified.

| # | Phase | Status | Evidence / blocker |
| --- | --- | --- | --- |
| 1 | Stop the crashes | **in progress** | Fixed: stale `VoiceFlowHost` binding, single-flight start guard, `AudioCapture.start` wrapped, 120 s timeout. Not confirmed: needs `adb logcat -b crash -d` from a reproduction. |
| 2 | Moonshine automatic insertion | **implemented + unit-tested, awaiting device test** | Root cause: the controller captured lambdas of a destroyed service, so `currentInputConnection` was null and insertion returned silently while the UI said "Inserted". Binding is now rebindable; `insertDictated` returns a result. 6 tests in `VoiceFlowHostTest`. |
| 3 | whisper.cpp recognition | **in progress** | Real fixes, not a timeout: `best_of = 1`, `temperature_inc = 0` (whisper's retry loop multiplied runtime on weak hardware), `no_timestamps`, thread count capped to cores/2 (max 4), timing logs in JNI. Root cause still to be confirmed by logcat. |
| 4 | Faster offline recognition / benchmarks | **not started** | Needs device measurements: load time, first-partial latency, RTF, memory, CPU. No 5× claim will be made without reproducible numbers. Moonshine Tiny stays the default. |
| 5 | Cloud engine settings | **not started** | Existing cloud config untouched. Needs: enable switch, provider, base URL, key, model, connection test, timeouts, privacy text. |
| 6 | Text enhancer action set | **partly done** | 4 modes + 6 tones + translation exist and are unit-tested. The 12 discrete actions in the brief are not all separate buttons yet. |
| 7 | Floating button and animations | **blocked** | Waiting on the five reference screenshots. Will not invent the design. |
| 8 | Appearance customization | **not started** | |
| 9 | Visual refinement | **not started** | |
| 10 | Preserve existing features | **maintained** | No feature removed. `main` untouched, PR #7 open. |
| 11 | Testing and verification | **in progress** | 721 JVM tests green at `b96e328`; 6 more added and awaiting a CI run. No instrumentation tests. No device results for the new fixes. |
| 12 | Release and git safety | **maintained** | No release published since beta.2. beta.1 and beta.2 untouched. Separate beta package kept. |

## Order of work

1. Confirm phase 2 on the device.
2. Read crash logcat → finish phase 1.
3. Read whisper logcat (`adb logcat -s GenZWhisper`) → finish phase 3.
4. Then phases 5, 6, 8, 9 in that order; 4 once there is a device to benchmark on; 7 when the
   screenshots arrive.

## What logcat gives us now

The native layer logs its own timings, so one dictation tells us where time goes:

```
adb logcat -s GenZWhisper
```

- `whisper_init: ok in N ms` — model load time
- `whisper_full: start, samples=…, threads=…, lang=…` — what was sent to the decoder
- `whisper_full: done in N ms, segments=…, chars=…` — decode time and output size
- `whisper_full: rc=… after N ms` — a real decoder failure instead of a silent empty result
