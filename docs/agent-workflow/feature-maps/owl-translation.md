# Owl phrase translation

The user writes a draft, taps the Owl and picks a target language. The draft is replaced by its translation, with a restore control and engine attribution.

## Sub-features
- `owl-ondevice`: Android ML Kit, iOS Apple Translation. Models download over Wi-Fi.
- `owl-cloud-ios`: the Google Cloud gateway, only after **Allow online translation** and Full Access. Quotas apply. The Google badge appears beside the eye.
- `owl-restore`: the restore control returns the original draft.
- `owl-cloud-android` (*P2 branch, pending decision D1*), `live-word-lookup` (*P5 branch, pending D1, D2 and D3*).

## How to get to it (user POV)
Type a sentence in a text field → tap the Owl → choose a target abbreviation.

## Driving it
- **Gateway:** `node --test services/phrase-translation/*.test.mjs` (simulated services). Never call the deployed gateway with real user text.
- **Android:** type `hola amigo` → tap the Owl → tap `EN` → dump: the field reads the translation and the restore control is visible → tap restore → the field reads `hola amigo`.
- **iOS:** the same, on a Mac simulator, with consent both on and off. With consent off, nothing is sent.

**Proof:** the field text before, after and after restore, and the attribution visible in the screenshot.

## Gotchas
- Cloud paths cost money and are metered. Use synthetic phrases and test counters only.
- Typing while a request is running must never let a stale result replace the draft.
- The keyboard height must not change when the attribution appears (iOS notepad item).
