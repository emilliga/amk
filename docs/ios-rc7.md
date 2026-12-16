# iOS RC7 Mac handoff — 16 October 2026

Source candidate 1.0.0, build 12. Android remains RC7/version 12; its symbol
layout now includes underscore and needs a rebuilt Android release to reach testers.

## Changes
- Swift Unicode Emoji 15.1 catalog: 3,773 entries, nine categories, official
  accessibility descriptions, recycled cells in a continuous collection view.
- Shift/caps and key previews update existing keys without detaching active touches.
- Explicit suggestion spacing, immediate punctuation cleanup and short-lived,
  context-anchored Undo; email/URL fields do not get automatic suggestion spaces.
- Shared conversational defaults and phrase candidates; translation sense IDs can
  be retained through replacements. This remains finite dictionary translation.
- Added `_` to both Android and iOS symbols layouts.
- Fixed the existing Swift personal-meaning call to pass the English string from
  the saved-word tuple, rather than passing the tuple to a String parameter.
- Generated Xcode app, extension and test targets include new Swift files,
  conversational resources, privacy text and Unicode attribution. Build versions
  agree across app and extension.
- README-MAC.md, ios/mac-build.sh and scripts/package-ios.py provide a portable,
  checksummed handoff with all eight dictionary parts and no signing material.

## Validation boundary
Swift syntax, project references, plists/scheme, generated emoji reproduction,
resource wiring and archive checksums are checked on Windows. XCTest regression
cases cover spacing, identifiers, Undo anchors/expiry, emoji and phrases but must
be executed using Xcode on the Mac. No UIKit type-check, Xcode build, XCTest run,
signed IPA or iPhone acceptance is claimed. Native-speaker data review remains open.

On Mac run `bash ios/mac-build.sh`, then follow README-MAC.md for device signing,
keyboard activation and acceptance checks. Do not distribute publicly until
the Mac and phone gates are completed.
