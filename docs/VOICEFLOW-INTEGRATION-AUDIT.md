# VoiceFlow integration audit

Why the beta APK shipped VoiceFlow code that nobody could reach, and what was changed.

## Symptom

After installing `v1.1.0-beta.1` on a Vivo Y31 5G, none of the VoiceFlow features were visible —
neither in the app's settings nor on the keyboard.

## What was ruled out first

The code was **not** missing from the APK. Searching the dex files of the published
`GenZ-Keyboard-v1.1.0-beta-arm64-v8a.apk`:

| Symbol | Occurrences in dex |
| --- | --- |
| `VoiceFlowSettingsSection` | 18 |
| `VoiceFlowPanel` | 14 |
| `WhisperEngine` | 10 |
| `genzwhisper` | 1 |

So this was not a build-variant, source-set, ProGuard or packaging problem. Both flavours
(`standard`, `fdroid`) compile the same `app/src/main` sources, and the classes were present.

## Root cause 1 — the settings page had no entry point

`SettingsPage` (in `MainActivity.kt`) is the navigation model for the settings app: every page is an
enum constant, and the settings home renders one tile per constant, grouped by category.

VoiceFlow was never added to that enum. Instead, `VoiceFlowSettingsSection()` was appended to the
bottom of `TypingPage(settings, SettingsPage.TYPING)` — the page titled **"Подсказки и
исправления"** (autocorrect and suggestions), under the group "Набор текста", *below* roughly
fifteen unrelated rows about autocorrect, dashes, capital letters, AI fix and incognito mode.

A user looking for voice settings has no reason to open the autocorrect page, and even arriving
there by accident would have to scroll past everything else. In practice the settings did not exist.

## Root cause 2 — the keyboard showed the old panel

`VoicePanel` decided which panel to draw like this:

```kotlin
if (flow != null && flow.config.engine != VoiceEngineKind.SYSTEM) {
    VoiceFlowPanel(...)   // new experience
    return
}
// old system recogniser UI
```

`VoiceFlowConfig.engine` defaults to `SYSTEM`. On a fresh install the condition was therefore
always false, and the keyboard drew the **pre-VoiceFlow panel** — same microphone circle, same
status text, no VoiceFlow branding, no history button, no route to the new settings. The new panel
could only appear after finding the buried setting and switching the engine, which root cause 1 made
effectively impossible.

Together: the code was shipped, wired, compiled and tested — and unreachable.

## Repair

Two small changes, no redesign, no removal of existing behaviour.

### 1. A real settings page

- New `SettingsPage.VOICE("Голос (VoiceFlow)", …)` constant.
- A new **"Голос"** group on the settings home, placed second (right after "Обновление"), with one
  tile that opens the page. It is on the first screen of settings.
- `VoiceSettingsPage()` (in `VoiceFlowSettingsSection.kt`) renders three sections:
  - **GenZ VoiceFlow** — master switch, microphone permission status with a working permission
    request, engine choice, recognition language.
  - **Модель на телефоне** — Tiny/Base/Small choice, download with live progress, installed-and-
    verified state, delete, memory warning.
  - **Облачное распознавание** — credential status and removal, endpoint, model.
  - **Текст и команды** — clean-up mode, voice commands.
  - **История** — enable/disable, clear.
  - **Приватность** — what leaves the device and what is stored.
  - **Диагностика** — native library loaded, model installed and size-checked, memory available,
    microphone permission.
- The section was removed from `TypingPage`.

### 2. VoiceFlow is the voice panel

`VoicePanel` now draws `VoiceFlowPanel` whenever VoiceFlow is enabled, for **every** engine:

- `LOCAL` / `CLOUD` → the recording, progress and result screens.
- `SYSTEM` → `SystemEngineBody` inside the same panel: the previous system recogniser still does the
  recognition (same `VoiceInput` instance, same permission flow, same fallback), but the panel now
  carries the VoiceFlow identity, the live transcript, a history button and a "Настроить" button
  that opens the new settings page.

Nothing about the system recogniser's behaviour changed — it is the same object driven by the same
`KeyboardActions.toggleVoice()` the old panel used.

## Preserved

- `KeyboardActions` interface untouched; no new methods.
- `VoiceInput` untouched.
- All existing settings pages, tiles and groups unchanged apart from one added tile.
- Both flavours build from the same sources; the production package `com.genz.keyboard` is not
  modified by the debug build.

## How to verify on a device

1. Install the new APK, open the GenZ Keyboard app.
2. Settings home → the **"Голос"** group with a **"Голос (VoiceFlow)"** tile is visible without
   scrolling far.
3. Open it: master switch, microphone status, engine, models, commands, history, privacy and
   diagnostics are all present.
4. In any text field, tap the keyboard's microphone: the panel is titled **VoiceFlow** and shows the
   engine name, even with the default system engine.
5. Switch the engine to "На телефоне", download Tiny, tap the microphone: recording waveform, timer,
   then the result screen with Insert.
