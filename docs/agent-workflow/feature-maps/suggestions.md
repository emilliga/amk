# Suggestion bar and alphabets

Owner requests on 11–12 Dec 2026: the typing language first, the common accented word first, capitals in every alphabet, and pinyin by context. Code: `SuggestionRanking.java` / `AMKCore.top` (ranking), `ChineseInput` + `ChinesePairs` (pinyin), `AdaptiveIme.updateShift` / `KeyboardViewController.refresh` (Shift). Tests: `Rc55FeedbackTest`, `ChineseInputTest`, `TypoAndLanguageTest`, `AMKCoreTests.testLanguageTestRanking`, `tests/alphabet_switch_shift_test.py`.

## Sub-features

- **Completions** across the enabled languages. Language tags appear on the chip ("House | ES / EN / …").
- **Accent restoration:** "cancion" gives Canción first. An accented spelling within 2× of the typed letters' rank leads them (perché).
- **Whole-word lead:** the typed letters lead when they are a known word, unless a completion in the same language is 100× more common (спасиб gives спасибо first).
- **Rare variants hidden:** a spelling over 50× rarer than the best same-letters spelling is dropped (kőszőnőm).
- **Other scripts after Latin:** typed in Latin letters, readings such as 方針 and 闹 come last, at most one.
- **Alphabet cycle (script key):** Latin → Devanagari → Cyrillic → Greek → pinyin → zhuyin → kana → romaji → Latin. The key shows the name of the next alphabet. At a sentence start, Shift is on for Latin, Cyrillic and Greek, and off for the rest.
- **Pinyin:** candidates are ranked by the character before them (`assets/chinese-pairs.tsv`). After 我, "xiang" gives 想.

## How to get to it (user POV)

Open a new note, type a few letters, and read the bar. Tap the script key (left of the emoji key) to change alphabet.

## Driving it

- **Android:** `uiautomator dump --windows` includes AMK's own window. Every key and bar chip has text and a content-desc with bounds, so a journey can tap keys by label and read the bar as text. No screenshots are needed.
  - `scripts/amk_drive.py`: `state`, `type <text> [--space]`, `clear`, `strip`, `cycle`.
  - `scripts/amk_langtest.py`: `latin`, `other` and `retest`. These are the 11 Dec language journeys, with the expected first word per case.
  - Open the note with `am start -f 0x10008000 -a android.intent.action.CREATE_NOTE -n com.google.android.keep/com.google.android.apps.keep.system.ui.SystemLauncherActivity`. The flags matter: without them Keep may reopen an old note.
  - Evidence is the JSON lines the scripts print (typed, bar, after space, editor).
- **iOS:** `AMKCoreTests` on Codemagic. There is no live driver: the iPhone needs a Mac or a manual check.

## Gotchas

- Identify a layout by its script key's description (the next alphabet), not by its first key: Latin, pinyin and romaji all start with "q".
- In a capitals layout, Greek has two "Σ" keys (ς and σ). Pick keys from a fresh dump after the first letter.
- `am force-stop` on AMK makes Android fall back to Gboard. Restore AMK with `ime set com.emili.adaptivekeyboard.preview/com.emili.adaptivekeyboard.AdaptiveIme`.
- Clear the note with `KEYCODE_DEL` key events (they go to the editor, not through AMK), then delete the note: Keep ⋮ → Borrar.
- The ranking ratios use the packs' ranks. Check real ranks in `direct-dictionary-cache/packs-v9/<code>.sqlite` before changing a ratio.
