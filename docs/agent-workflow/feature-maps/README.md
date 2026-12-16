# AMK feature maps

One file per user-facing flow. Each file uses the same four sections: **Sub-features**, **How to get to it (user POV)**, **Driving it**, **Gotchas**. These are pstack's feature-map sections, with "Driving it" covering adb/UI Automator on Android and XCUITest on iOS.

A journey proves a feature only when it runs on the real surface (a real text field, through AMK's keys) and captures the evidence named in its file. If a precondition is missing, report the journey as failed and add the reason under Gotchas. Never weaken the journey so it passes.

| Feature | File | Touched by |
|---|---|---|
| Enable and select AMK | [enable-keyboard.md](enable-keyboard.md) | every device check |
| Choose and switch languages | [languages.md](languages.md) | P4, P6 item 3 |
| Type offline in another app | [offline-typing.md](offline-typing.md) | P1 (D3), P4, P5 |
| Tap between adjacent keys | [adjacent-keys.md](adjacent-keys.md) | P6 item 2 |
| Word meanings and etymology | [word-details.md](word-details.md) | P4, P6 item 1 |
| Owl phrase translation | [owl-translation.md](owl-translation.md) | P1, P2, P3, P5 |
| Numbers and symbols layer | [numbers-layer.md](numbers-layer.md) | P6 item 4 |
| Emoji picker | [emoji.md](emoji.md) | P6 item 5 |
| Personal words and automatic learning | [personal-words.md](personal-words.md) | P6 item 6 |
| Suggestion bar, ranking and alphabets | [suggestions.md](suggestions.md) | 11–12 Dec 2026 language test |

Shared identifiers:

| | Android | iOS |
|---|---|---|
| IME / extension | `com.emili.adaptivekeyboard/.AdaptiveIme` (Store), `com.emili.adaptivekeyboard.preview/com.emili.adaptivekeyboard.AdaptiveIme` (Preview) | AMK keyboard extension |
| Test field | Any app; use a new draft in a notes app | App launch argument `--keyboard-test`, button `Test input`, text view `keyboard-test-input` |
| Key handles | UI Automator dump of the IME window; key text such as `h`, `123`, `ABC`, `▦` | Accessibility IDs `amk-key-<letter>` |

**Update (12 Dec 2026):** on Android, `uiautomator dump --windows` does read AMK's keys and bar as text, and `scripts/amk_drive.py` drives journeys by key label. See [suggestions.md](suggestions.md). Handover entries from 13 Dec name the map they used (`scripts/handover.py check`).

**Status (25 Nov 2026):** these maps are seeded from source and the existing tests (`ios/UITests/AMKSetupUITests.swift`, `docs/phone-testing.md`). **No journey has been driven live yet**: this PC has no adb or JDK and there is no Mac. The first device run should confirm each label and correct the maps.
