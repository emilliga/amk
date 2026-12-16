# AMK menu and completion update — 19 October 2026

## RC10 follow-up
- Add Adaptive Multilingual Keyboard below the main setup heading, before Enable AMK.
- Prefix Enable AMK with the Eye of Horus glyph U+13080, using the bundled
  Egyptian font. The decorative glyph is excluded from screen-reader labels.
- Rename the personal-word button to Add your own words, translated in all
  eight catalogs. Left-align all secondary bottom buttons and their expanded
  actions; keep Done centered with AMK green (#026162) and white lettering.
- Apply the branding, button label/alignment and Done color to corresponding
  iOS screens. Keep its simple centered-logo completion.
- Android completion presents each selected language once, then automatically
  starts the existing closing screen. A tap can advance early. Reduced motion
  keeps full-text pages and automatically finishes after the last page.
- Add regression coverage for single/multiple language boundaries, delayed
  redraws, reduced-motion page scheduling and Unicode typing durations.
- Android version: 1.0.0-rc10 (15). A portable iOS RC10 source handoff includes
  current sources, all required resources, Mac instructions and checksums.
- Copying the Android installer to Documents/DAPS/AMK/App was denied by this
  session's filesystem permissions. Deliverables remain in the session outputs
  folder for manual copying. The iOS ZIP copy to the same folder was also denied.
- Validation: Android compilation, all 183 JVM regressions, four localization
  tests, APK v2/v3 signing and all 34 packaged asset hashes/sizes pass. The iOS
  archive verifies all 61 files against checksums and validates the dictionary
  stream hash/size. Its plists, shared scheme, project resource paths and emoji
  catalog pass structural checks. Swift/UIKit compilation and physical-device
  visual/animation acceptance still require a Mac and phones.

## Follow-up menu revisions
- Android section order: Enable AMK, Your languages, Keyboard appearance.
- Enable AMK contains only the requested instructions, bold warning heading,
  privacy explanation and Open keyboard settings button. Choose AMK is removed.
- Language choices save on every change; the last selected language cannot be
  deselected. No confirmation button or confirmation toast remains.
- First use preselects only the device's default supported language, with English
  fallback. Existing saved selections are preserved. Reset restores that default.
  iOS extension preferences use the same first-use rule.
- Language names are localized and sorted using the device locale on Android and iOS.
- Appearance subtitle: Make it yours, select your theme color. Black remains the
  unsaved theme default.
- Translations, automatic capitals and origins are always enabled, including for
  users whose older saved settings disabled them. The three switches are removed
  on both platforms; password and non-prose field safeguards remain in place.
- Privacy information is a direct Android bottom button. Android and iOS
  expandable buttons no longer show plus/minus symbols.
- Android completion cycles the heading and italic typewriter motto through only
  the selected languages. Each phrase has a reading pause; tapping still starts
  the existing Egyptian-sign/logo ending. Reduced motion shows full phrases and
  skips the closing animation. iOS retains the requested simple green/logo ending.
- Added setup and warning translations in all eight catalogs.

Validation: Android RC9 (versionCode 14) builds with JDK 17 / SDK 36. All 175 JVM
regressions and four localization tests pass, APK v2/v3 signatures verify, and
all 33 packaged asset hashes/sizes match. The APK is available in this session's
outputs/AMK-1.0.0-rc9.apk. Copying it to Documents/DAPS/AMK/App was denied by
session filesystem permissions; the user must copy this APK there manually.
No Play upload, Xcode build or physical-device acceptance was performed. Device review
should check first use and saved choices, locale sorting, persistence after leaving
Setup, last-language protection, reset, core features after upgrading from disabled
settings, and completion in one/multiple languages with animations on/off.

## Implemented locally
- Black is the unsaved default on Android and iOS; saved appearance choices are preserved.
- Android Offline by design and Tester tools are collapsed behind +/− controls. iOS offline details are also collapsible.
- Android drops superseded suggestion work between expensive dictionary/origin queries. Phone measurements remain pending.
- Done saves selected Android languages without an overlapping confirmation toast, then opens the completion screen.
- Approved Android text: You're all set! / Every word opens a world. Unlock your best self. The phrase types in italics with fixed wrapping, above the logo.
- A tap anywhere starts the green ending with a blinking cursor and four decorative Egyptian signs, ending with the Eye of Horus. These are decorative, not a claimed Egyptian translation. After a one-second hold, only the central logo remains, shrinks over 900 ms and disappears into a 320 ms star flash. Setup then finishes; the IME is left running.
- Brand green: #026162, matching the existing icon colour resource.
- Noto Sans Egyptian Hieroglyphs is bundled under SIL OFL to avoid missing system glyphs; license included in assets/licenses and automatically available in credits.
- Android respects disabled system animations and pauses the timeline when not visible.
- iOS follows the owner's simplified direction: Done shows green with a centred logo for 1.5 seconds, then dismisses the completion view. It does not terminate the iOS app or remove its App Switcher card. Backgrounding cancels the pending close.
- New button/heading/phrase/tap strings translated for en/de/es/fr/it/hu/pt/tr using existing device-language localization.
- Contraction suggestions remain proposed only; no new ambiguous autocorrections introduced.

## Validation and limits
Modified Java and Swift syntax checks passed. New localization coverage checked in all eight UI languages. Bundled font cmap covers all four chosen glyphs; SIL license retained.
Android RC8 (versionCode 13) now builds using the existing JDK 17 / SDK 36 tools. All 175 JVM regressions pass; native Android compilation, APK v2/v3 signature verification and all 33 asset hashes/sizes pass. RC8 certificate matches DAPS/App RC4, supporting an in-place update. No Xcode build, device animation acceptance or store upload performed.
RC8 source and licensed font assets are prepared for the authorized AMK GitHub repository. APK installers and signing credentials remain outside Git.

## RC8 installer
APK: outputs/AMK-1.0.0-rc8.apk (also work/amk/build). Copying to Documents/DAPS/AMK/App was attempted and denied by session filesystem permissions; user must copy the provided APK manually. RC4 was preserved.
