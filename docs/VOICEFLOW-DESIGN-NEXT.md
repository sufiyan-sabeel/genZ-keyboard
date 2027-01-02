# VoiceFlow — design for the next three pieces

No code from this file is enabled in the app. It is the plan the next sprint works from.

## 1. Voice Edit Mode — interface

### Workflow

```
select text in any field
        ↓
keyboard toolbar → ✎ Edit            (only shown when a selection exists)
        ↓
VoiceFlow panel opens in EDIT state   ("what should I do with it?")
        ↓
speak → transcript of the instruction
        ↓
VoiceEditEngine.apply(selected, instruction)
        ↓
PREVIEW:  original  |  proposed       (both visible, nothing replaced yet)
        ↓
   [Cancel]      [Replace selection]
        ↓
replace only the selection, keep undo
```

### Where it lives

Inside the existing VoiceFlow panel — no new screen, no floating window.

| State | Panel shows |
| --- | --- |
| `SELECTION` | the selected text (truncated to 3 lines) + "say what to do" |
| `LISTENING` | the existing waveform + Cancel |
| `PROCESSING` | spinner, "привожу в порядок…" |
| `PREVIEW` | original vs proposed, **Replace** / **Cancel** / **Try again** |
| `ERROR` | the real provider message + Retry |

### Interaction rules

- the ✎ Edit button appears **only** when `InputConnection.getSelectedText()` is non-empty; with no
  selection the button is hidden, not disabled — no dead control
- the selection is captured **before** the panel opens; a stale selection (field changed, cursor
  moved) is detected by comparing the selection on Replace with the one captured, and refused with
  "выделение изменилось — выделите заново"
- Replace uses `InputConnection.setComposingText("", 1)` then `commitText(proposed, 1)` over the
  selection; the surrounding text is never touched
- undo: remember `selected` and offer "Отменить" for one step, exactly like the dictation undo
- Cancel at any point returns to the keyboard with the selection intact

### What stays out of scope

- no automatic replacement — the user taps Replace or nothing happens
- no edit while the field is a password field (`InputType.TYPE_TEXT_VARIATION_PASSWORD`)
- no edit across app switch: if the IME loses the connection, the preview is discarded

## 2. Recording modes — technical plan

| Mode | Gesture | Lifecycle | Notes |
| --- | --- | --- | --- |
| Tap-to-toggle (today) | tap mic → record, tap → stop | existing | keep as default |
| Hold-to-talk | `detectTapGestures(onPress)` → start on press, `tryAwaitRelease` → stop | stop on `onPress` cancellation too | needs a small delay (~150 ms) before starting so a quick tap still toggles |
| Continuous | toggle + no automatic stop; silence is trimmed later | stop on panel close, keyboard hide, or explicit Stop | cap at 5 minutes, then auto-stop with a message |
| Recording lock | long-press mic → lock; tap the lock icon to release | survives panel collapse, not keyboard hide | a locked recording is still stopped by `onDestroy` |

Common rules for all four:

- **permission** checked before every start; denial shows the existing message, never a crash
- **one session at a time**: `start()` is single-flight already
- **no background service** — recording only while the keyboard is on screen
- **audio focus / interruptions**: register `AudioManager.OnAudioFocusChangeListener`; a phone call
  stops the recording and keeps the audio so the user can retry
- **lifecycle**: `onFinishInputView`, `onWindowHidden` and `onDestroy` all stop the capture and
  release `AudioRecord`
- **accessibility**: every control has a content description; hold-to-talk has a toggle equivalent
  for users who cannot hold

## 3. Provider and engine roadmap

| Option | Status | Cost | Evidence needed before switching |
| --- | --- | --- | --- |
| whisper.cpp (Tiny/Base/Small) | integrated, **not device-verified** | ~80 MB APK, model 32–190 MB | RTF on the Vivo Y31 for each size |
| sherpa-onnx offline (Moonshine Tiny, Parakeet 110M) | integrated, Moonshine reported working by the user | ~47 MB APK, model 30–132 MB | accuracy comparison against whisper Tiny |
| sherpa-onnx **online** (streaming) | not integrated | new model family, separate download | a partial-result benchmark; it needs a streaming model, not our offline ones |
| VAD (sherpa `Vad`) | not integrated | small model (~1 MB) | does it cut silence without clipping speech ends? |
| Cloud transcription | exists | user's key | already optional, off by default |
| Separate cleanup provider | not split today | — | only if a second provider adds real value |

Order of work, if the device results justify it:

1. measure whisper vs Moonshine RTF and accuracy on the Vivo Y31 (one dictation each is enough for a
   first read)
2. only then consider streaming: it is a **new model download**, not a switch
3. VAD last — it helps long dictation, not short phrases

Nothing above replaces a working component without that evidence.
