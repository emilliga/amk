# Emoji picker

The user taps the emoji key (`☺`) next to `123` to swap the letter keys for a scrolling emoji grid with categories, recently used emoji and multilingual search.

## Sub-features
- `open-emoji`: tapping `☺` opens the grid on **Recently used** (iOS `KeyboardViewController.swift` `case "☺"`, `addEmojiRows`; `ios/Keyboard/EmojiPicker.swift`). Android: `AdaptiveIme.java` emoji mode, `EmojiLibrary.java`.
- `categories`: the tab row jumps to a category, and scrolling updates the selected tab.
- `recents`: inserted emoji move to the front of Recently used (`AMKPreferences.recordEmoji`).
- `search`: **Search emoji** types into AMK's own field. Keywords in all eight languages match (`heart`, `szív`, `kalp`).
- `memory-budget` (P6 item 5): opening emoji must not push the iOS extension over its memory limit. Since P6, iOS reads `assets/emoji-grid.json` (values and labels, about 170 KB) for the grid. `assets/emoji-search.txt` (keywords) is read only on the first search. The 3.8 MB `assets/emoji-catalog.json` is Android-only.

## How to get to it (user POV)
In any text field with AMK active, tap `☺`. Tap a face to insert it, then tap **ABC** to return to the letters.

## Driving it
**iOS (XCUITest, simulator via Codemagic `ios-check`):** `testAMKExtensionCanBeSelectedAndTypeWithoutFullAccess` taps `amk-key-☺`, waits for `emoji-category-0`, then reads the `amk-emoji-grid` accessibility value (`footprint N MB, emoji open +M MB`). It asserts that M stays under 12 MB and that the grid is still present 2 s later. The value is attached to the test result as **AMK emoji footprint**. `AMKCoreTests.testEmojiGridAndSearchStayWithinTheExtensionMemoryBudget` checks the data alone: the grid decode adds under 4 MB and the search index under 16 MB.

**iOS (physical iPhone):** tap `☺` in Notes and WhatsApp. AMK must stay the active keyboard. On a Mac, filter Console for subsystem `amk.keyboard`, category `emoji`: each open logs `emoji opened: footprint …`. The whole extension should stay under about 40 MB.

**No Mac or Xcode:** `python tests/ios_emoji_budget_test.py` checks the file budgets, that the grid and the search file are in the same order, and that no iOS code or the Xcode project loads `emoji-catalog.json`.

**Android:** type a few letters → dump → tap `☺` → dump (the grid and category tabs are present) → tap a face → **ABC** → dump.

## Gotchas
- The 25 Nov report "AMK closes after tapping the emoji button" was, in the 1.0.1 (46) crash reports, a `UIAlertController` presented from a keyboard button (the Owl tester-code prompt), not memory. Guardrail G8 blocks alerts in the keyboard. Get the tester's build number and `.ips` before blaming the emoji picker.
- The simulator does **not** enforce the extension memory limit, so a simulator run that stays open is not proof on its own. Use the footprint value and a physical iPhone.
- If AMK falls back to the Apple keyboard, look in Settings → Privacy & Security → Analytics & Improvements → Analytics Data for a `JetsamEvent` or an `AMKKeyboard` crash report.
- Regenerate all emoji files with `scripts/generate-emoji-catalog.py`. `--check` fails if any of them is stale.
