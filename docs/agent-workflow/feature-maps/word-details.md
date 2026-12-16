# Word meanings and etymology

After a completed or selected word, the user taps the original word on the strip to open its meanings, alternatives and etymology (the "origin panel").

## Sub-features
- `open-details`: tapping the original word opens the panel. The keys hide and the panel replaces the strip (`AdaptiveIme.java` `originMode`; iOS `WordDetailsPresentation.swift`).
- `choose-sense`: picking another sense updates the translations.
- `online-notes`: with consent, Kaikki word notes and the cached Google fallback (iOS) fill in missing notes.
- `origin-language` (Pixel, 15 Dec 2026): origins are grouped by the language they are written in (`OriginGroups`, OriginGroupsTest). Native ones are shown as written, or translated from their own language. English ones get the "Original dictionary note (English)" label and are translated. Check: phone in Spanish, `casa ` → tap casa. "Del latín casa…" shows with no English label, and "Inherited from Old Spanish…" turns Spanish. iOS already worked per paragraph.
- `toggle-close` (commit `a8c6477`): a second tap on the same word closes the panel. Tapping a different word switches the panel to that word. **Android passed on the Pixel 9 Pro on 25 Nov 2026 (Preview rc38).** iOS is pending a Codemagic run.

## How to get to it (user POV)
Type `casa ` (with the space), then tap **casa** on the strip.

## Driving it
**Android:** type `c a s a space` by tapping keys → dump → tap the original-word chip → dump (the panel is present and the keys are hidden) → tap the same chip → dump (the panel is gone and the keys are visible: the P6 expectation).

**Proof:** three dumps or screenshots (before, open, closed). For P6, the closed state after the second tap is the pass condition.

## Gotchas
- Tapping an alternative on the strip (for example **casilla** under **Casa**) also replaces the typed word. The panel then shows the new word, and its chip toggles the panel the same way.
- AMK's IME window isn't in `uiautomator dump`, so read positions from a screenshot. On 25 Nov 2026 the original-word chip was at screen pixel (201, 1243) on the Pixel 9 Pro.
- The Casilla etymology panel showed the garbled line "Etymology substrateder.?" (a dictionary data issue for P4, not part of this feature).
- Online notes need consent and the network. Test them offline to prove the local path alone.
- Harmful senses (`mono`, `negro`, `macaco`) must never surface. Include one of them in each P4 acceptance run.
