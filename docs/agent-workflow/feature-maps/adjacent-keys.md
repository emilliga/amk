# Tap between adjacent keys

Fast typing and taps near a key edge produce the intended letter, once, with the correct case.

## Sub-features
- `edge-taps`: a tap on the border between two keys resolves to the nearest key centre (`KeyTouchGeometry.java`, iOS `KeyboardTouchSurface.swift`).
- `rollover`: a second finger lands before the first lifts. Both letters appear once, in order.
- `shift-case`: the first letters of a sentence get the right case after punctuation or a newline, with Shift and with Caps Lock.
- `typo-suggest` (*P6 item 2, implemented 25 Nov 2026*): `ths` → **the**, `theexample` → **the example**. These are offered on the strip only; AMK never corrects by itself.
  - Trigger: the token has at least three letters, isn't a known word in any enabled language (rank 50,000 or better), has no completion among the 20,000 most common words, isn't a personal word, and isn't a name or acronym (a capital mid-sentence, or all capitals).
  - `TypoSuggestions` keeps each language's 20,000 most common words in memory, loaded on the first unrecognised word. It scores a keyboard-aware edit distance (neighbouring key 0.5, swapped letters 0.6, doubled letter 0.5, other edits 1.0; accents folded) plus a small frequency term, with other languages +0.4 after the detected one. It returns up to three corrections plus a split into two or three common words. Corrections lead the strip, cheapest first.
  - Rare listed words (rank 20,000–50,000, at least 6 letters; often frequent misspellings such as `goverment`) get at most two fixes. A fix must be 20 times more frequent and one neighbouring-key, swapped, doubled or missing letter away. About 0.7% of rare words get an offer.
  - Latency: 3–5 ms per unknown word on the desktop JVM (three languages × 20k words). It runs on the suggestion worker; the phone figure is checked in the final device session.

## How to get to it (user POV)
Type quickly in any text field.

## Driving it
- **Unit tests first:** `tests/KeyTouchGeometryTest.java` (needs a JDK).
- **Android device:** UI Automator dump → take the bounds of `t` and `y` → tap the shared edge (the midpoint ±2 px) 20 times → count the letters in the field (pull the text back through a dump).
  - Rollover: `adb shell input motionevent DOWN x1 y1`, `... DOWN x2 y2`, then the two UPs. Exact multi-touch support varies; if it can't be driven, mark it pending and do it by hand.

**Proof:** a tap log with coordinates, the resulting text, and a screen recording (`adb shell screenrecord /sdcard/amk-keys.mp4`; pull it to the external drive if it is large).

## Gotchas
- `input text` bypasses AMK and proves nothing here.
- Key bounds change between layouts and themes. Re-dump after every layout change.
