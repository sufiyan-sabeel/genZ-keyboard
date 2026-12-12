# GenZ Keyboard — device test plan (Vivo Y31 5G, Android 16)

Manual checklist for the VoiceFlow build. Each item says what to do, what you should see, and how to
report it. Tick **PASS** / **FAIL** and add a note. Do not skip the FAIL rows — they are the ones
worth having.

Test build: `genz-keyboard-arm64-apk` artifact from the GitHub Actions run (debug, package
`com.genz.keyboard.debug`). It installs **alongside** the published app, so your existing keyboard
and settings are not touched.

---

## 0. Install

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 0.1 | Download the arm64 APK artifact, unzip it, tap the `.apk` on the phone | Installer opens, no "invalid package" error | ☐ |
| 0.2 | Allow "Install unknown apps" for your browser/file manager when asked | Install completes | ☐ |
| 0.3 | Open the app | Onboarding screen appears | ☐ |

If install fails with `INSTALL_FAILED_NO_MATCHING_ABIS`, the phone is not arm64 — stop and report.

## 1. Enable the keyboard

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 1.1 | Onboarding → enable GenZ Keyboard in *Settings → System → Languages & input → Virtual keyboard* | Toggle stays on | ☐ |
| 1.2 | Choose it as the current keyboard | Keyboard appears | ☐ |
| 1.3 | On Vivo/OriginOS: check *Settings → Apps → GenZ Keyboard (debug) → Battery → allow background activity* | Not killed while typing | ☐ |

## 2. Normal typing (regression)

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 2.1 | Open Notes, type a sentence | Letters, space, backspace, shift all work | ☐ |
| 2.2 | Swipe across a word (glide typing) | Word is entered | ☐ |
| 2.3 | Type a misspelled word | Suggestion appears in the strip | ☐ |
| 2.4 | Long-press a key | Accented/symbol alternatives appear | ☐ |
| 2.5 | Switch language via the space bar (if more than one layout enabled) | Layout changes | ☐ |
| 2.6 | Open emoji panel | Emoji grid renders | ☐ |

## 3. Microphone permission

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 3.1 | Open the keyboard, tap the mic button | Mic permission request appears (first time only) | ☐ |
| 3.2 | **Deny** the permission, tap the mic again | Clear message: "Нужен доступ к микрофону" + button to allow. No crash | ☐ |
| 3.3 | Grant the permission, tap the mic | Panel opens, no error | ☐ |

## 4. Voice settings

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 4.1 | App → typing settings → "Голос (VoiceFlow)" | Section visible with engine/model/cleanup/commands | ☐ |
| 4.2 | Engine → "На телефоне" | Model list appears with sizes | ☐ |
| 4.3 | Model → Tiny → "Скачать модель" | Progress advances to 100%, then "Модель «Tiny» скачана" | ☐ |
| 4.4 | Interrupt a download: start it, turn on airplane mode mid-download | Error toast, no half-installed model (the button still offers to download) | ☐ |
| 4.5 | Turn airplane mode off, download again | Completes | ☐ |
| 4.6 | Choose Small model on this phone | If RAM is short, a "Недостаточно памяти" row appears instead of a silent failure | ☐ |
| 4.7 | Delete the model, download it again | Both succeed | ☐ |

## 5. Offline transcription (the important one)

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 5.1 | **Turn off Wi-Fi and mobile data.** Confirm no connection | — | ☐ |
| 5.2 | Engine = "На телефоне", model = Tiny | — | ☐ |
| 5.3 | Open a text field, tap the mic, say: *"This is a test of the offline keyboard."* | Waveform moves while you speak, timer counts | ☐ |
| 5.4 | Tap "Готово" | Progress runs, then the result screen shows the text | ☐ |
| 5.5 | Compare the transcript with what you said | Close to correct; no network error | ☐ |
| 5.6 | Tap "Вставить" | Text appears at the cursor | ☐ |
| 5.7 | Repeat with the Base model | Slower, usually more accurate | ☐ |

Record for the report: phone model, model used, seconds of audio, seconds to transcribe, whether the
text was usable.

## 6. Insertion and cursor behaviour

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 6.1 | Put the cursor in the middle of existing text, dictate, insert | Text lands at the cursor, not at the end | ☐ |
| 6.2 | Select a word, dictate, insert | Selection is replaced sensibly, no duplicated text | ☐ |
| 6.3 | Insert right after a word with no space | A space is added automatically | ☐ |
| 6.4 | Dictate in a multiline note | Line breaks preserved, no jumping | ☐ |
| 6.5 | Dictate into a password field | No dictation offered / blocked, no crash | ☐ |
| 6.6 | Edit the transcript on the result screen, then "Вставить" | Your edited version is inserted | ☐ |
| 6.7 | Tap "Вернуть как было" after inserting | The inserted text is removed | ☐ |

## 7. App switching and lifecycle

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 7.1 | Start recording, switch to another app mid-recording | Recording stops cleanly, no crash, no orphan mic | ☐ |
| 7.2 | Start recording, press Home | Same as 7.1 | ☐ |
| 7.3 | Open a result screen, close the keyboard, reopen it | Your edited transcript is still there | ☐ |
| 7.4 | Rotate the phone during the result screen | Layout stays usable | ☐ |
| 7.5 | Type in WhatsApp, then in the browser, then back | Keyboard follows the field, no stale text | ☐ |

## 8. Cancellation

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 8.1 | Start recording, tap "Отмена" | Returns to idle immediately | ☐ |
| 8.2 | Record ~20 s, tap "Готово", then "Отмена" during "Распознаю…" | Processing stops within a second or two, nothing is inserted | ☐ |
| 8.3 | After 8.2, dictate again | Works normally (the engine was not left in a bad state) | ☐ |

## 9. Clean-up and commands

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 9.1 | Cleanup = "Без ИИ", say *"um so i think we should uh meet tomorrow"* | Fillers and repeats removed, capitals added | ☐ |
| 9.2 | Cleanup = "ИИ" with a key configured | Punctuation and corrections applied | ☐ |
| 9.3 | Cleanup = "Выкл" | Raw transcript, untouched | ☐ |
| 9.4 | Say *"we meet at five, new line"* with commands on | Text inserted, then a line break | ☐ |
| 9.5 | Say *"put a full stop at the end"* (command word inside a sentence) | Inserted literally, **no** punctuation command fires | ☐ |
| 9.6 | Turn commands off, repeat 9.4 | Everything inserted literally | ☐ |

## 10. Low memory

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 10.1 | Open many heavy apps, then try the Small model | Warning about memory, or a clean error — never a crash | ☐ |
| 10.2 | While transcribing with Base, start a heavy game/app | Keyboard survives; worst case a clear error | ☐ |
| 10.3 | After a failed transcription, dictate again | Works, or explains why it cannot | ☐ |

## 11. History

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 11.1 | Settings → "Помнить последнюю расшифровку" ON | — | ☐ |
| 11.2 | Dictate once, close and reopen the panel | "Последняя расшифровка" button appears | ☐ |
| 11.3 | Tap it | The text returns to the result screen | ☐ |
| 11.4 | Turn the toggle OFF | History is cleared, the button disappears | ☐ |

## 12. Cloud engine (optional)

Only if you want to test it; needs a key.

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| 12.1 | Engine = "Облако" with an OpenAI or Groq key already saved | Panel says "звук уйдёт в OpenAI/Groq" before recording | ☐ |
| 12.2 | Dictate with internet on | Transcript returned | ☐ |
| 12.3 | Turn on airplane mode, dictate | Clear network error, no hang, no crash | ☐ |
| 12.4 | Engine back to "На телефоне" | Panel says the recording stays on the phone | ☐ |

---

## What to send back

For each FAIL: the step number, what happened, and a screenshot or the exact message. Also useful:

- `adb logcat -s GenZKeyboard GenZWhisper AndroidRuntime` while reproducing a crash (if you have
  adb; otherwise a screenshot of the error is enough).
- Phone free RAM at the time (Settings → About phone → RAM), for the memory items.
