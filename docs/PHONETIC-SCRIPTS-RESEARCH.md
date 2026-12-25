# Phonetic input scripts in Expressive Keyboard 11.3.4 — research

Nothing here is integrated. This is what exists, how it works and what it would cost.

## Shared shape

All three are **pure Kotlin, no dependencies, no assets**: the transliteration tables live in the
source. That is why they are cheap to port and why they need no model download.

| Script | File | Lines | Hook |
| --- | --- | --- | --- |
| Bangla (Avro-style) | `BanglaPhonetic.kt` | 211 | `Composer.BANGLA_PHONETIC` → `BanglaPhonetic.compose(raw)` in `KeyboardService` |
| Ethiopic (Amharic, Tigrinya) | `Ethiopic.kt` | 95 | `Composer.ETHIOPIC` → `Ethiopic.compose(raw)`; punctuation row via `withEthiopicPunct` in `KeyboardData` |
| Sinhala | `SinhalaInput.kt` | 89 | `SinhalaInput.edit(before, text, visual, pending)` at three points in `KeyboardService`, plus a `sinhalaVisual` setting |

## Bangla — `BanglaPhonetic`

- Algorithm: longest-match rule tables. `VOWELS` (independent letter + dependent sign) and
  `ConsRule` (consonant or sign) ordered longest-first, with a `Prev` state machine
  (`START / VOWEL / CONSONANT / SIGN`) deciding whether a vowel becomes its own letter or a
  kar sign, and where the hasanta (`\u09CD`) goes.
- Examples in the source: `amar → আমার`, `bangla → বাংলা`, `kemon → কেমন`,
  `dhonyobad → ধন্যবাদ`, `swadhIn → স্বাধীন`.
- Layout: plain QWERTY (Latin keys). Language entry in Expressive:
  `L("bn-phonetic", "BN", "বাংলা (Avro)", …, QWERTY, dict = "bn", hasCase = true, composer = BANGLA_PHONETIC, autoCorrect = false)`.
- Dependencies: none. Assets: none.

**Compatibility with GenZ:** GenZ already has Bangla as a native Indic layout
(`indic("bn", …)` in `Languages.kt`) and its `Composer` enum is
`NONE, HANGUL, TELEX, PINYIN, KANA` — no phonetic composer. Adding one means: one enum value,
one `when` branch in the service's composer dispatch, one language entry, no new assets.

**Isolatable:** yes. `BanglaPhonetic.compose(String)` is a pure function — it can be unit-tested
with no Android at all.

## Ethiopic — `Ethiopic.kt`

- 95 lines, syllable-based: Latin consonant + vowel maps to a fidel (`sel → ሰል`, `selam → ሰላም`).
- Needs the `ETHIOPIC_ACCENTS` hint row (a string constant in `Languages.kt`) so the vowel keys are
  discoverable, plus `withEthiopicPunct` for the punctuation row.
- Languages: `am` (Amharic), `ti` (Tigrinya), `hasCase = false`, `autoCorrect = false`.
- Dependencies: none. Assets: none.

**Compatibility:** same as Bangla — one composer value, one dispatch branch, language entries, and a
small keyboard-row tweak for punctuation. GenZ has neither Amharic nor Tigrinya today.

## Sinhala — `SinhalaInput.kt`

- Different shape: it is an **edit** function, not a whole-word composer. It receives the text
  before the cursor, the new key and a `pending` state, and returns the corrected composition.
  That is why it is hooked at three places in `KeyboardService` and needs `sinhalaVisual`.
- 89 lines, no deps.

**Compatibility:** the most intrusive of the three — it changes the typing path rather than
composing on commit. It needs its own hook in GenZ's service and careful handling of the
composition region.

## What a port would need

1. `Composer` values: `BANGLA_PHONETIC`, `ETHIOPIC` (+ `SINHALA` if taken).
2. Service dispatch in the composer `when`.
3. Language entries (`bn-phonetic`, `am`, `ti`, and Sinhala if taken) — GenZ's `Languages.kt`
   `L(...)`/`indic(...)` helpers.
4. Ethiopic: the accent hint row + punctuation row.
5. Tests: per-language transliteration tables (word in → script out), the vowel sign vs
   independent letter decision, hasanta placement, punctuation pass-through, mixed Latin/script.

## Licence

MIT (Expressive Keyboard). The tables are facts about the language, but the code is theirs — an
independent implementation of the same rule tables is the clean route, exactly as was done for
`UserVariants`.

## Recommendation

**Bangla phonetic is the best next candidate**: it is a pure function, needs no assets, needs no
layout work, and GenZ already ships Bangla — users just cannot type it phonetically today.
Ethiopic is a close second (two new languages). Sinhala last, because it changes the typing path.
