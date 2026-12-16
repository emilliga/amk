# AMK iOS build 25 — tester notes

## Changes
- Language abbreviations appear beneath each word in the suggestion/translation strip.
- The toolbar contains Setup; the Undo button has been removed.
- Etymology opens with the word in a larger heading and a star at the right.
- Tap the star to save/remove a word. In the AMK app, open Favorite words and tap
  an entry to read its saved etymology offline.
- Added 35 noun senses in all eight languages and 453 language-specific origins
  to the small bundled dictionary. Downloaded dictionaries retain priority.

## Please check on your iPhone
1. Enable your usual languages and type a word. Check that each language code is
   below its word and that Setup is the only toolbar action.
2. Tap a completed word to open its details. Check heading, etymology, scrolling,
   and the star at the top right. Tap the star to save it.
3. With Allow Full Access enabled for App Group sharing, open AMK → Favorite words.
   Open the saved entry, restart AMK, reopen it, then remove it using its star.
4. Without Full Access, check that keyboard-local saving works and that the
   detail screen explains the requirement for sharing favorites with the app.
5. Without downloading packs, try water, house or Turkish cennet with the relevant
   languages enabled. Cennet should show its Arabic/Persian/Turkish word history.
6. Check QWERTY/QWERTZ/AZERTY, accents, emoji, translations and custom colours as usual.

Favorites and their notes stay on device. Full Access supports local app/keyboard
sharing; typed text is never uploaded.

## Delivery
Source: 29f53bf. Native gate passed: 30 unit tests and 3 UI tests, TEST SUCCEEDED. Apple upload accepted and processing VALID. Assigned to AMK RC12 Internal; Apple confirms IN_BETA_TESTING.
https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6adf382d4a72334e32e54e75
