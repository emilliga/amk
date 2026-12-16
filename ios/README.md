# AMK iOS RC10 source candidate - Mac handoff

RC10 updates the welcome branding, left-aligns secondary menu buttons, uses an
AMK-green Done button and renames the personal-word action to Add your own words.
It includes the RC9 device-language defaults and settings revisions. See
[current menu handover](../docs/menu-typing-2026-10-19.md). The iOS ending remains
the simple green screen with the centered logo. Xcode and iPhone checks are pending.

For a Windows-only workflow, see [cloud build and TestFlight upload](../docs/ios-cloud-build.md).

Start with [README-MAC.md](../README-MAC.md). Run `bash ios/mac-build.sh` on a Mac
to build both targets and run XCTest in an installed Simulator. See
[RC7 changes and validation limits](../docs/ios-rc7.md).

RC7 adds the full emoji catalog, persistent Shift touch targets, suggestion spacing,
punctuation cleanup, Undo and conversational resources. The notes below describe
the RC3 baseline and are historical where RC7 differs. No signed IPA is supplied.

# AMK iOS 1.0.0-rc3 source prototype

This is a native UIKit app plus a custom keyboard extension for iOS 16 and newer. It is a source project, not a signed downloadable iPhone installer. This Windows session checked Swift syntax, project references, plists and scheme structure; it could not compile Swift/UIKit or run XCTest. Xcode compilation and device validation are pending.

## Build on a Mac

1. Keep this `ios` directory next to the repository `assets` directory. Open `AMK.xcodeproj` in Xcode. No CocoaPods, Swift packages or XcodeGen are needed.
2. Select the AMK and AMKKeyboard targets. In Signing & Capabilities choose your Apple development team and unique bundle identifiers you own (the extension identifier must extend the app identifier). The project defaults are com.emili.amk and com.emili.amk.keyboard.
3. Select the AMK scheme and an installed iPhone simulator. Build, then run Product > Test to execute AMKCoreTests. Alternatively use `xcodebuild -project ios/AMK.xcodeproj -scheme AMK -destination 'platform=iOS Simulator,name=<installed iPhone simulator>' test` from the repository root.
4. Connect an iPhone, select it as the destination, and run the host app using your signing team. Follow Xcode's device trust/developer-mode prompts where needed.
5. In iPhone Settings > General > Keyboard > Keyboards > Add New Keyboard, enable AMK. Switch to AMK in Notes. Open its Setup button to select languages and configure preferences. Full Access is not required.
6. For distribution, validate on devices, then use Xcode Archive with appropriate Apple signing and provisioning. No signing credentials or IPA are included here.

## Behavior and limits

The keyboard provides eight language checkboxes; offline prefix and accent suggestions; translations after word completion; tap-to-replace translation chips; White, Black and Grey appearances; held backspace; automatic sentence capitals; and explicitly saved words in named personal languages. The white eye on teal icon is included. Google Translate has been removed; no network translation is included. The personal-word editor is inside the keyboard: tap Language name, Word or English meaning and type with AMK's keys, then Save. Settings and words are private to the extension, not synchronized with the host or Android.

The host app contains setup guidance, the logo and dictionary credits. The extension alone contains the shared compressed database (about 257 MB), streaming it into about 913 MB of private storage on first use. Memory, startup time, query latency and UI layout still need iPhone measurements.

Apple uses its system keyboard for secure fields and certain phone fields, and apps can disallow custom keyboards. The extension shows a switch key only when `needsInputModeSwitchKey` requires it; Face ID devices can provide the system globe outside the extension. See [Apple custom keyboard guide](https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/CustomKeyboard.html) and [needsInputModeSwitchKey](https://developer.apple.com/documentation/uikit/uiinputviewcontroller/needsinputmodeswitchkey).

Test translations after suggestion taps, spaces and punctuation; replacement with trailing punctuation/emoji and selected text; stale cursor targets; mes prefix filtering; cafe/koszonom accent suggestions; personal-word saving/persistence; held deletion cancellation; eight language toggles; themes; portrait/landscape; and switching fields/apps. Real iOS API behavior and extension memory limits must be checked before shipping.

The candidate also adds up to 40 scrollable suggestions, seven emoji categories, sourced origin notes on hold with a Setup option, and native dictionary capitalization. Translated replacements apply sentence casing without carrying German noun capitals into unrelated target languages. The 8 data parts form one gzip stream; the database hash is verified after extraction.

## Checks available on Windows

Install the pinned packages in `tests/ios-qa-requirements.txt` into a temporary environment, then run `python tests/ios_structure_test.py`. This parses Swift syntax and checks project structure; it does not type-check UIKit, link, sign, run XCTest or validate the UI. The project can be regenerated with `python scripts/generate-ios-project.py`.

Bundled dictionary licenses and source checksums are in `assets/licenses` and `docs/lexicon-manifest.json`. The data are finite Wiktionary word senses, origins and subtitle-ranked vocabulary, not exhaustive vocabulary or context-aware translation.

RC3 also includes shared native-language labels, apostrophe-normalized English
contractions, sourced simple inflections and device-language menus. Localized origin
notes currently cover Holland/Holanda only; other non-English notes show a localized
availability message. Both targets include the localization resources.
