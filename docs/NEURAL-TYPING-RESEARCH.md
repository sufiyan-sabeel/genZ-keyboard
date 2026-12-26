# Neural typing intelligence in Expressive Keyboard 11.3.4 — feasibility

Nothing here is integrated and nothing should be copied wholesale. This maps what exists, what it
needs and where it would touch GenZ.

## What Expressive has

| Module | Lines | Job |
| --- | --- | --- |
| `NeuralLM.kt` | 391 | Masked-language-model rescoring of suggestions |
| `NeuralSwipe.kt` | 796 | Swipe (glide) word decoding |
| `TypingRanker.kt` | 42 | Tiny INT8 dense layers (3 layers) scoring a short candidate list |
| `TypingWeights.kt` | 124 | Weight loading / quantisation helpers |
| `TypedCorrection.kt` | 55 | Decides whether the typed word may be auto-corrected; caches per word |
| `PredictionContext.kt` | 61 | Snapshot of the ≤96 characters left of the caret, previous two words |

## Models and their cost

From `app/src/main/assets/ml/` (37 MB in the repo):

| File | Size | Used by |
| --- | --- | --- |
| `rubert_tiny2_mlm_int8.onnx` | 29.7 MB | `NeuralLM` |
| `rubert_tiny2_vocab.txt` | 1.1 MB | `NeuralLM` |
| `swipe-model.bin` | 3.8 MB | `NeuralSwipe` |
| `swipe-latin.bin` | 3.8 MB | `NeuralSwipe` (Latin variant) |
| `FUTO-LICENSE.txt` | — | separate licence for the model files |

**That is the first hard fact: this is not free.** +37 MB of APK, an ONNX runtime, and a separate
third-party licence for the weights (FUTO), on top of the MIT code.

## How it plugs in

`TypedCorrection.Request.calculate()` calls `WordPredictorEngine.correctionForCommit(word,
language, strength, previous, touches, previous2)`; `PredictionContext` feeds the previous words
and checks `matchesComposition` / `atWordBoundary`; `TypingRanker` only ever sees a short candidate
list (numbers, never the words themselves) and its scratch buffers are thread-local.

`TypingRanker` is deliberately privacy-shaped: `tapFeatures()` sends **geometry, edit cost and
frequency only** — no strings leave the device.

## GenZ's side

`WordPredictorEngine` (in `WordPredictor.kt`) is the same lineage:

- `predict(word, previous, undo, lang, capitalizeNext, strength, autoCorrect, touches, sys,
  wholeWord, cancelled): PredictionSnapshot?` — GenZ's single entry point
- `learn / forget / decayedCount`, personal dictionary, `prepare()`, `invalidate()`
- **no `correctionForCommit`**, **no `PredictionContext`**, **no `TypingRanker` hook**
- **no swipe/glide decoder** in the predictor (GenZ has `GlideTyping` in the keyboard UI, not a
  neural decoder)

## API gaps to close before any port

| Expressive needs | GenZ today |
| --- | --- |
| `WordPredictorEngine.correctionForCommit(...)` + `Correction(text, confident)` | not present — `predict()` returns a snapshot |
| `PredictionContext` (previous two words, word boundary, URL check) | previous word only, passed as a string |
| `FieldFlags` (autoCorrect / password / uri) | scattered in the service |
| `KeyTouch` list with `dx`, `dy` per keystroke | `touches: List<KeyTouch?>?` **exists** in `predict()` — good |

So the touch-geometry plumbing GenZ already has. The missing parts are the correction-for-commit
entry point and the context snapshot.

## Risks

1. **Autocorrect regressions.** `TypedCorrection` decides *whether* to correct — getting that
   wrong changes text the user typed. This is the highest-risk area of a keyboard.
2. **APK size + memory.** 37 MB and an ONNX runtime; `rubert_tiny2` at 30 MB int8 loaded in a
   process that already runs VoiceFlow models is a real memory question on a 4 GB phone.
3. **Licence.** Model weights are FUTO-licensed, not MIT — they would need their own notice and
   possibly separate distribution.
4. **Cold start.** Loading an ONNX model on keyboard open is the kind of thing that makes a
   keyboard feel slow.

## Privacy

Good news: the ranker's features are numbers (geometry, cost, frequency); nothing textual leaves
the device, and everything runs offline. The masked-LM rescoring is also local — the `.onnx` file
ships in the APK. No network call was found in these modules.

## Recommendation

**Do not port the neural stack as a first step.** In order:

1. port `PredictionContext` alone (61 lines, pure, testable) — it improves the context GenZ's
   existing predictor gets, with no model and no size cost;
2. then `TypedCorrection` (55 lines) **on top of GenZ's `predict()`**, replacing the missing
   `correctionForCommit` with an adapter — testable with the existing predictor tests;
3. only then consider `TypingRanker` (42 lines of math, needs weights) behind a setting, measured
   on a real device;
4. `NeuralSwipe` and `NeuralLM` last: biggest models, biggest risk, separate licence.

Any of those steps must keep the current behaviour when the model is absent — a keyboard that
falls back to today's predictor rather than failing.
