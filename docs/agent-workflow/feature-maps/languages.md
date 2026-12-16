# Choose and switch languages

The user picks the languages AMK suggests and translates between. Suggestions draw on every enabled language.

## Sub-features
- `select-languages`: AMK app → **Your languages**: check the languages and confirm. At least one is required ("Select at least one language").
  - *Owner, 14 Dec 2026:* the list shows the languages switched on ("Turned on"), then the 9 most spoken AMK languages ("Most spoken"). The search icon beside the heading, or **Find N more languages** below the list, opens a search box over every language. It matches the shown name, the English name or the code, ignoring case and accents. The order is fixed while the screen is open. Logic: `LanguageMenu` (Java and Swift); tests: `LanguageMenuTest`, `AMKCoreTests.testLanguageMenu`.
- `download-packs`: each language's pack downloads and shows **Ready offline**. Deselected packs can be removed (**Download deselected**).
- `mixed-typing`: suggestions across the enabled languages, in a mixed-language sentence.
- `detected-first` (*P6 item 3, implemented 25 Nov 2026*): suggestions in the language of the sentence being typed come first.
  - `LanguageDetector` (Java and Swift) reads the last six completed words of the current sentence. Each word adds frequency evidence, split evenly between the enabled languages that share it, so `fall`, `die` and `con` move little. Letters such as ñ, ß, ő and ş add evidence too.
  - It names a language only when the leader scores at least 0.6 and leads by at least 0.3. Otherwise ranking stays as before.
  - The detected language's completions get +150,000, more than the whole frequency range.
  - On Android the detected language is also Owl's default source; the old per-word vote is the fallback. iOS Owl keeps Apple's `NLLanguageRecognizer`.
  - Tests: `tests/TypoAndLanguageTest.java` covers all eight languages and the stickiness cases. `AMKCoreTests.testTypoAndLanguageParity` runs the same cases in Swift.

## How to get to it (user POV)
Open the AMK app → **Your languages**. In the keyboard, the language abbreviations appear on the translation strip.

## Driving it
**Android:** open the app with `adb shell monkey -p com.emili.adaptivekeyboard.preview 1`, then tap the checkboxes found in a UI Automator dump. To reach a language outside the list, tap the search button (content description "Search languages") and type part of its name. In a notes draft, type `ciao` with Italian enabled → Italian suggestions. Disable Italian → its words and accent variants disappear.

**iOS:** use the app's language settings, then the `keyboard-test-input` field.

**Proof:** screenshots of the strip before and after changing a language, plus the pack state (**Ready offline**).

## Gotchas
- Pack downloads need the network and enough free space. Check the space before starting.
- Ambiguous words (`fall`/`Fall`, `die`, `con`) belong to several languages. Use them as the test for P6 item 3, together with the 17 Nov casing case in `docs/handover.md`.
