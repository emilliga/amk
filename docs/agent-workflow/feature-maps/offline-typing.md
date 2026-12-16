# Type offline in another app

With installed packs and no network, the user types in any app: suggestions, accents, translations and word notes work from local data. **Nothing typed leaves the device.**

## Sub-features
- `offline-suggest`: prefix suggestions in each enabled language (`mes` → `message`, with no translation chip).
- `offline-translate`: after a completed word, the strip shows the original plus its translations; tapping a translation replaces the word.
- `sensitive-fields`: password, visible-password, web-password and numeric-password fields show no suggestions. Incognito (`IME_FLAG_NO_PERSONALIZED_LEARNING`) fields learn nothing.
- `no-egress`: no network traffic carrying typed text, with or without a network connection.

## How to get to it (user POV)
Turn on airplane mode, open a notes app or Chrome, and type.

## Driving it
**Android:**
```text
adb shell cmd connectivity airplane-mode enable    # or toggle Wi-Fi/data in quick settings
adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/event   # or open a notes app draft
adb shell uiautomator dump /sdcard/amk.xml && adb pull /sdcard/amk.xml evidence/    # find the key bounds
adb shell input tap <x> <y>                          # tap AMK keys one at a time: m, e, s
adb exec-out screencap -p > evidence/offline-mes.png
```
Use **taps on key bounds**, not `adb shell input text`, which bypasses AMK's touch handling.
- Password check: Chrome → a page with a password field, type → no suggestion strip.
- Incognito check: Chrome incognito → type a made-up word → it is not offered later in a normal field.

**Proof:** screenshots of the strip for `mes`, for a translation and for the password field. Also the output of `python tests/guardrails_test.py`, whose G2 check is the static proof that only reviewed code can open connections.

## Gotchas
- There is no separate offline build (decision **D3**, owner, 25 Nov: one app version). The app holds `INTERNET` for pack downloads, ML Kit models and features the user turns on. "Offline" means it works with no network. The requirement is that nothing typed leaves the device unless the user explicitly asks to translate or look it up (D1), from an allowed field, through an opt-in. Guardrails G1, G2 and G2b enforce it. In airplane mode, `no-egress` holds trivially; with a network, check that the Online word notes and online translation switches are off and that no request leaves.
- A Chrome page with a password field needs network access unless you use a saved local page.
- Restore airplane mode afterwards.
