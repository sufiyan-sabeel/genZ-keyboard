# VoiceFlow 2.0 — what PixelBoard is, and what came out of it

## The reference repo

**PixelBoard** (Akshayykadam/PixelBoard) is **not a keyboard**. It is a **GPL-3.0 patch bundle**:
Morphe `.mpp` patches that modify an installed **Gboard** APK, plus a release APK that installs the
patch tool. Its README advertises "Pixel 11 Series Rambler Voice Typing & AI Writing Assistant for
any Android".

Consequences:

| Question | Answer |
| --- | --- |
| Is there voice UI source to port? | **No.** 520 files: patch bundles (`.mpp`), patch JSON, build scripts, docs, release notes |
| Where does the voice typing come from? | **Google's Gboard + Gemini** — closed source, server side |
| Licence | **GPL-3.0** — incompatible with copying code into this project |
| Can we reuse its APK or patches? | No: it patches Gboard internals we do not have |

So: **concepts only, no code**. Same conclusion as the Expressive Keyboard audit, but stricter —
there is nothing to read but the feature list.

## Feature compatibility matrix

| PixelBoard feature | How it works there | In GenZ today | Decision |
| --- | --- | --- | --- |
| Gemini Rambler voice typing | Gemini + Gboard, online | VoiceFlow: whisper.cpp, sherpa-onnx, optional cloud | **keep ours** — offline first, no Google dependency |
| Natural dictation (fillers, punctuation, capitalisation) | Gemini prompt | `LocalSpeechClean` (fillers, stutters) | **implemented this round** |
| Verbatim mode | Gemini setting | Exact wording toggle | already exists |
| In-draft voice editing ("delete the last sentence", "replace") | Gboard editing commands | `VoiceEditEngine` (engine + tests, no UI) | engine exists, UI later |
| Floating mic / expanded toolbar / listening animation | Gboard UI | VoiceFlow panel (Compose) | **not started** — UI redesign |
| Recording modes (hold / toggle / continuous / lock) | Gboard | tap-to-toggle only | planned, not built |
| AI Writing Assistant | Gemini | AI cleanup modes (Original/Clean/Grammar/Natural) | already exists |
| Material 3 Expressive styling | Gboard theme | GenZ has its own theme system | keep ours |
| Settings (verbatim, punctuation, language, engine) | Gboard settings | Voice settings section | extended this round |

## What was implemented

`NaturalDictation` (pure Kotlin, no Android, no network, 21 unit tests):

- filler words removed (ru + en) and stutters collapsed — now for repeated **phrases** of any length,
  not just one or two words
- spoken "scratch that" / "отмени это" removes the previous sentence
- capital letter at each sentence start, full stop at the end
- optional spoken punctuation ("comma", "question mark", "new paragraph") — **off by default**,
  because "the period is long" is a sentence, not a sign
- every option is a flag; exact wording still bypasses the whole pipeline

Wired into `VoiceFlowTextEnhancer`'s local path (clean mode, and the input to AI modes), with a
**Natural punctuation** toggle in Settings → Voice and a config field.

## What was not done

- **New voice UI** (floating microphone, expanded toolbar, listening animation, duration, pause and
  resume, minimise/restore) — a Compose redesign of `VoiceFlowPanel`, not started
- **Recording modes** — hold-to-talk, continuous, lock: designed earlier, not built
- **In-draft voice editing UI** — the engine exists; the selection-aware interface does not
- **Device testing** — nothing here has run on a phone
