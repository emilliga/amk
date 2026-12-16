# iOS build 30 — rounded favorites and AMK eye

Release target: 1.0.0 (30), existing AMK RC12 Internal TestFlight group.

- Bold vector Eye of Horus matches the Android AMK mark, at the far right of
  the toolbar, tinted with the selected key colour in every theme.
- Favorites use a custom five-point star with quadratic rounded corners in
  both the keyboard and containing app; filled/outline state stays accessible.
- Word details has no Back to keyboard button. Tap the word, origin text or
  empty panel area to return. A star plus an 8-point surrounding margin keeps
  details open. Meaning choices retain their selection-and-return action.
  Dragging still scrolls; VoiceOver retains a Back to keyboard custom action.
- Grey band above AMK is unresolved. No unsupported host-view changes or
  speculative sizing changes were made. Apple only permits a custom keyboard
  to draw in its primary input view. Confirm whether the reported strip is
  outside AMK or inside its suggestions area on a physical phone.
  Reference: https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/CustomKeyboard.html

Validation pending: full native simulator unit/UI gate, signing/upload,
Apple processing, existing group membership, and screenshot inspection.
Physical cross-app verification remains required for the grey band.

Local verification: Swift syntax, Xcode project references, plist/scheme and
whitespace checks passed. 34 Python regression checks passed; broad discovery
also hit two module errors: missing QA-library path (fixed for the separate
structure check) and a pre-existing ignored ja-Kana pack-cache hash mismatch.
No dictionary data changed in this release. Native gate remains mandatory.

First native attempt stopped before tests/upload: the tap subclass called a
superclass convenience coder initializer. Removed custom initialization and
use inherited UIKit initialization with the delegate set at attachment.
The full native gate will rerun; no build 30 was uploaded by that attempt.
All 14 pack checks now pass after restoring the ignored ja-Kana SQLite cache
from its existing verified compressed archive.

Corrected release source 0ca1050: all 42 native unit tests and all 3 UI tests
passed (TEST SUCCEEDED), including real-extension favorites/margin/dismissal.
Codemagic run: https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6ae264eb206ce93970c702e4
Signing, Apple upload/processing and verified group membership remain pending.

## Release audit - 29 October 2026

Apple API confirms build 1.0.0 (30), identifier
2c69e9d9-525a-4c71-b7e7-e9de85093faf, processingState VALID and completed upload
with no errors/warnings/infos. Existing AMK RC12 Internal group read-back does
not include build 30; its internal state is READY_FOR_BETA_TESTING. Assignment
to that existing group remains the next release step. Build 29 remains the last
confirmed group build. This supersedes the pending signing/upload status above.
Captured simulator previews were inspected in the preceding release session;
retained in docs/ios-build-30-previews/. Physical-device checks remain pending.

## TestFlight group assignment complete - 29 October 2026

Owner requested delivery to the existing tester group. Added build 1.0.0 (30),
2c69e9d9-525a-4c71-b7e7-e9de85093faf, to AMK RC12 Internal
(87cda18d-4f23-4342-8db6-12699dde851e). Apple API read-back confirmed membership,
internalBuildState=IN_BETA_TESTING and autoNotifyEnabled=true. Build processing
is VALID. This supersedes earlier pending group-assignment notes. No new tester
invitations, external beta submission or public release. Next upload number: 31.
