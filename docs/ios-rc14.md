# iOS RC14 / build 19 — implementation and release gate

The containing app now exposes Languages, Customize keyboard and Try your
keyboard. Eight active languages match Android, with all 14 dictionary/library
definitions retained. Language switches select/download and deselect/remove.
The last selected language cannot be unchecked. Pending transfers check whether
the language is still selected and verify that again before installation.

App and extension declare the same App Group, group.com.emili.amk. Preferences
use per-key timestamps and retain synchronized copies in extension-local defaults
for use when Full Access is disabled. Existing extension-local preferences remain
the fallback. Previously downloaded extension-local packs remain discoverable.
Shared dictionaries are copied to the keyboard's local storage on its dictionary
worker, so synced packs can remain usable after Full Access is disabled. Combined
SQLite indexes stay local to the extension; only selected packs are indexed.
Concurrent app/extension downloads use unique temporary paths.

The colour editor uses Apple's full colour picker for background, letters and
buttons, with a keyboard preview. Save persists the draft; Cancel discards it.
Both the app and compact keyboard settings expose the editor. The keyboard uses
a self-sizing UIInputView and rebuilds visible keys on appearance independently
of dictionary availability. The app's typing field requests focus after the
view appears. These changes still require a physical-iPhone acceptance check.

The project generator includes app-group entitlements, new shared controllers,
the dictionary catalog/schema in the containing app, and an XCTest UI target.
Both targets declare own/shared UserDefaults reasons CA92.1 and 1C8F.1, plus
disk-capacity E174.1. Typed text has no network path; downloads fetch dictionary
addresses only. No tracking or collected data types are declared.

Validation includes structural Swift/project/plist checks, localization coverage,
unit checks for curated story locale/scoping and preference migration/validation,
and simulator UI checks for eight language switches, the colour editor and
the editable typing-test screen. The UI tests exercise the containing app, not
installation/selection of the extension in Settings. Do not claim physical
keyboard verification from them. The first Xcode run compiled app/extension but
failed the new resource test because Bundle.main referred to the standalone
test runner; DeviceText now uses its target class's resource bundle instead.

Release prerequisites:

1. Obtain the owner's explicit App Group approval after automatic approval review
   rejected registration for missing permission/scope authorization.
2. Register that group, assign ONLY com.emili.amk and com.emili.amk.keyboard,
   and generate new App Store profiles with the existing distribution certificate.
3. Verify profile entitlements, refresh only existing encrypted profile secrets,
   and retain previous profiles locally outside Git.
4. Require the latest Xcode unit/UI gate to pass before the signed TestFlight job.
5. Upload with fresh build number 19 (Apple currently has valid builds 17 and 18).
6. Verify Apple's receipt/processing before reporting upload completion.

The owner explicitly approved platform uploads on 21 October 2026, superseding
the earlier local-only instruction, and then approved the recommended App Group
in response to the separate shared-storage permission question. The group and
both assignments are registered. Both existing App Store profiles were refreshed
through Apple's portal after the Developer-role API key could not create profiles.
Their exact group/bundle/team/certificate was verified before refreshing only
the two existing encrypted profile secrets. The distribution key/API key remain
unchanged, and old profile copies are retained outside Git.

Final source cfc0654 passed run 39619520220 with 20 unit and 2 UI tests. Signed
TestFlight workflow 39621371121 is dispatched for build 19, with another simulator
gate before signing/upload. Apple receipt/processing remains to be verified.

Apple references:
https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/CustomKeyboard.html
https://developer.apple.com/documentation/xcode/configuring-app-groups
https://developer.apple.com/documentation/bundleresources/app-privacy-configuration/nsprivacyaccessedapitypes/nsprivacyaccessedapitype

Retry 39623610176 on e609c9e passed all 20 unit tests but reached the hosted
30-minute job limit shortly after the UI runner started. Signing/upload never
began. Cold simulator migration alone took 10m48s. The simulator job allowance
is now 60 minutes; all 20 unit and 2 UI tests remain mandatory. Build 19 has
not yet appeared in Apple's read-only build listing.
Simulator checks now build only the selected simulator architecture; the separate device archive still builds its normal release architectures.

Adjusted signed build 19 retry:
https://github.com/emilliga/adaptive-multilingual-keyboard/actions/runs/39629064625
Dispatched from 3b7266d. Verify completion before claiming TestFlight availability.

Run 39629064625 failed the typing UI test (no keyboard/focus), after all 20 unit
tests and the settings/colour UI test passed. Upload skipped. The UI test now
explicitly taps the text view, retains keyboard visibility and typed-value
assertions, and stops on failure. Validate the full suite before any upload.

## Final Codemagic result — 22 October 2026

Build 20 on 333baf2 passed 20 unit and 2 UI tests, archive/export, Apple validation
and upload in Codemagic run 6ad9e8a38a524d15d6a5fb0b. Apple confirms VALID and
READY_FOR_BETA_TESTING internally; external state READY_FOR_BETA_SUBMISSION.
The containing-app encryption declaration clears build 19's compliance blocker.
No external beta review or tester invitations were submitted. Physical-iPhone
keyboard-extension acceptance remains pending. See codemagic-ios.md for setup.

Tester access enabled on 22 October: build 20 is assigned to the existing
AMK RC12 Internal group alongside 18. One existing internal tester is present.
Apple confirms IN_BETA_TESTING internally and autoNotifyEnabled=true; external
state remains READY_FOR_BETA_SUBMISSION. The tester can update via TestFlight.
