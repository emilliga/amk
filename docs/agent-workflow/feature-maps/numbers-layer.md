# Numbers and symbols layer

The bottom row switches between letters, numbers and symbols, emoji and the dedicated number pad.

## Sub-features
- `to-symbols`: `123` (next to the emoji key) opens the numbers and symbols layer; `ABC` returns to the letters.
- `number-pad`: `▦` opens the dedicated number pad. Numeric fields open it automatically.
- `number-pad-placement` (*P6 item 4, implemented 25 Nov 2026 on `claude/p6-keyboard-upgrades-a7c28d`*): `▦` is visible **only on the numbers and symbols layer**, placed right after `ABC`. The space bar gives up exactly `▦`'s width, so the row keeps its total. The letters layer has no `▦`, and the digit row ends at `0`.
  - Android: `KeyboardLayout.bottomRow(symbols)` and `KeyboardLayout.weight(key,row)` are shared by `AdaptiveIme` and the Appearance preview. Weights: `▦` 1 (as wide as `☺`), space 4.2 instead of 5.2. Checked by `tests/KeyboardFeaturesTest.java`.
  - iOS: `KeyboardAppearance.symbolRows` and `keyWeight(_:in:)`. Weights: `number-pad` 1.3 (as wide as `ABC`), space 4.5 instead of 5.8. Checked by the keypad section of `AMKSetupUITests`.

## How to get to it (user POV)
In any text field, tap `123`.

## Driving it
**Android:** dump on the letters layer → assert there is no `▦` (P6) → tap `123` → dump → assert the bottom row order is `ABC`, `▦`, emoji… and record the space bar width → tap `▦` → the number pad appears → tap `ABC` → the letters return and there is no `▦`. Check the Appearance preview (`KeyboardAppearance.java`) the same way.

**iOS:** the same assertions on the extension's bottom row in the simulator.

**Proof:** bottom-row bounds from the dumps on each layer, plus screenshots, in portrait and landscape.

## Gotchas
- Touch targets must stay at least 48 dp (Android) and 44 pt (iOS) after the space bar is shortened.
- Numeric input fields bypass the letters layer, so test a plain text field.
