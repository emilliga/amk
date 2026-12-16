# AMK iOS 1.0.1 (31) — Android parity and linked brightness

6 November 2026. Source: `2cf462c538f78edee07d22bfd306b270f5415f96`.

Available to the existing **AMK RC12 Internal** TestFlight group. The build's
saved What to Test notes cover the upgrade and brightness acceptance checks.
No new testers, external-beta submission or public App Review submission.

## Changes

Recent Android rc19–rc28 behavior is ported to iOS: paired meanings and
etymologies; keyboard-preserving Meanings; lion/feather synonyms; explicit
Kaikki lookup for missing headword details; held-word exploration; pinned
source-language choices; automatic missing-word equivalents; cleaner owl
phrase targets; held-word deletion; White/default and named color palettes;
menu, compact-layout and localized 34-second tutorial updates. Existing shared
dictionary, origin and emoji assets remain the source of offline content.

The fourth **Brightness** slider below RGB scales red, green and blue together.
It updates the RGB controls and live preview, retains the color through a drag
to black and back, and applies to Background, Letters or Buttons. Save, Cancel
and named palettes use the existing RGB storage. All eight UI languages have
labels. An initially black color with no preceding hue brightens neutrally.

Machine equivalents use Apple Translation on supported iOS 18+ language pairs;
missing models may require iOS permission. Word results remain in memory and
dictionary senses take precedence. Phrase replacement rechecks editor context.
Online detail lookup requires Full Access and an explicitly opened headword;
only the word/language go to Kaikki. Source and privacy notices are updated.

## Validation and release

- All 49 native unit tests and all 3 real-extension simulator UI tests passed,
  including proportional brightness, zero-to-color recovery and Save/Cancel.
- Swift syntax for 25 files, four Xcode targets, plist/scheme checks, signing
  script syntax, 4 focused iOS Python tests and 5 localization tests passed.
- Earlier broad Python discovery: 46 passed; one module could not load because
  generated `build/language-packs/es.sqlite` is absent. No dictionary data changed.
- Codemagic run: https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6aee256a24e1ec237556ebed
- Signed archive/export, Apple validation and upload passed with no errors.
  Apple accepted delivery `ca391842-a287-486d-8691-583718818efc` at 19:17:58 UTC.
- Apple processing completed; build 1.0.1 (31) was added to AMK RC12 Internal
  (`87cda18d-4f23-4342-8db6-12699dde851e`) and membership was read back.

The marketing version is 1.0.1 because Apple closed the approved 1.0.0 train
(errors 90062/90186). Earlier failed compile/UI/version-validation runs uploaded
nothing. The native M2 workflow is pinned to Xcode 26.5 after latest-pool delays;
GitHub runners remain blocked by the account's billing/spend limit. No paid plan
or new credentials were enabled. Signing material and binaries stay out of Git.

## Artifact and remaining acceptance

`AMK-1.0.1-31.ipa` — **8,777,885 bytes**.

SHA-256: `865a44038f272714f8899920bac8a1ee4d365d44432309601f301af23e48fe60`.

The signed artifact/checksum and simulator captures are retained by the private
Codemagic build. Chrome blocked automated artifact download; owner-assisted
local retrieval, SHA-256 verification and App-folder copy remain pending.
Do not claim the local backup is complete until verified. Physical iPhone,
third-party-host layout, haptics and model-download acceptance remain tester work.
