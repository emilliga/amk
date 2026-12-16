# AMK iOS RC10 source candidate — start on a Mac

RC10 includes the updated setup branding, left-aligned secondary buttons and
AMK-green Done button, plus RC9's phone-language default, locale-sorted language
names and always-enabled core features. The iOS completion remains the simple
green screen with the centered logo. This is a source handoff; an Xcode build and
iPhone acceptance testing are still required. See docs/menu-typing-2026-10-19.md
in the repository for the Android changes and validation record.

This folder contains the iOS app, keyboard extension, Xcode project, tests and all
eight compressed dictionary assets. Keep **ios** and **assets** together.
Use a clean checkout for the simulator checks.

## 1. Build and test in the Simulator

Install full Xcode from Apple, open it once to complete setup, and install an
iOS Simulator runtime in Xcode Settings if prompted. Select Xcode in Settings >
Locations > Command Line Tools. This project targets iOS 16 and newer.

Open Terminal, type `cd `, drag this unzipped folder into Terminal, then press
Return. Run:

```sh
bash ios/mac-build.sh
```

The script verifies the handoff checksums when present, finds an installed iPhone
simulator, builds both app and keyboard, and runs AMKCoreTests without signing.
Logs and the test result bundle go in `build/mac`. If needed, select a specific
simulator using `AMK_DESTINATION='platform=iOS Simulator,name=<installed name>'`.

## 2. Run on your iPhone

1. Open **ios/AMK.xcodeproj**. Choose scheme **AMK**.
2. In Xcode Settings > Accounts, add your Apple account.
3. Select each target **AMK** and **AMKKeyboard**, then Signing & Capabilities.
   Enable automatic signing and choose the same development team for both.
   If needed, replace `com.emili.amk` with an identifier you own and set the
   extension to that identifier plus `.keyboard`.
4. Connect and unlock the iPhone, trust the Mac, and enable Developer Mode if
   requested. Choose that iPhone as the run destination, then press **Run**.
5. On the iPhone: Settings > General > Keyboard > Keyboards > Add New Keyboard >
   **AMK**. Switch to it in Notes using the system globe key. **Full Access is
   not required.** Use Setup inside the keyboard to select languages and theme.

Allow roughly **2 GB free space**. First use streams the bundled dictionary into
about 913 MB of private storage; first-use duration and extension memory still
need measurement on iPhones. A Simulator pass is not device acceptance.

## 3. Check before distributing

- Rapid two-finger typing after the first capital, manual Shift and Caps Lock.
- Suggestions, automatic spacing, punctuation cleanup, Undo and cursor movement.
- Eight language toggles, accents, phrase completion and word translations.
- Emoji categories, flags/skin tones/combined emoji, scrolling and deletion.
- Personal words, origins, themes, rotation, small screens and switching apps.
- Storage, first extraction, typing latency and extension restarts on real devices.

Apple uses its system keyboard in secure fields; some apps disable third-party
keyboards. Emoji glyph support depends on the iOS version. Language data still
need native-speaker review.

For TestFlight/App Store distribution, use your Apple Developer distribution
team, Archive in Xcode, validate in Organizer and complete App Store Connect.
This handoff contains source, **not a signed IPA**. Windows syntax/project checks
passed; Xcode compilation, XCTest execution and iPhone testing are pending.
