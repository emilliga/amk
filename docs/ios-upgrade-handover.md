## iOS upgrade candidate after build 41

- **Owl:** AMK → Translation languages lets users choose up to three Owl languages independently of typing dictionaries. The same screen prepares Apple model pairs on iOS 26 or later. Apple determines pair support. Check uncached Italian ↔ French and German ↔ Spanish on an iPhone, including the download prompt, airplane mode, and switching the selected set. Confirm the Google badge stays absent and the result replaces only the intended draft text.
- **Typing:** AMK no longer rewrites a finished word and its separator from an asynchronous capitalization lookup. Suggestion taps verify the original document, text, cursor, and selection before editing. Recheck fast typing, typing immediately after accepting a suggestion, and moving the cursor between words in Notes and WhatsApp.
- **Stability:** Opening an empty field no longer eagerly opens the SQLite packs or decodes the full conversational dictionary; Owl can read its small phrase file separately. Emoji recents no longer build a full catalog index on each opening, and collection callbacks validate indices. The keyboard asks SQLite to release cached pages on memory warnings. Repeatedly open the keyboard, tap Owl and Emoji, return to typing, and switch host apps. If it falls back to the iOS keyboard, record the time, iOS version, host app and last action, then collect the matching AMKKeyboard crash or JetsamEvent. The root cause of the reported exits has not been confirmed.
- **Vocabulary:** The offline starter doubles to 3,000 ranked words per language for all eight iOS languages (24,000 total, about 197 KiB of additional uncompressed JSON). The generator verifies the source SHA-256. Existing full packs are unchanged. Verify suggestions before downloads and after installing a full pack.

Keep the notepad entries open until the iPhone checks pass and delivery is verified. No TestFlight upload has been made for this candidate.

### Verification status, 13 November 2026

Use an iPhone 13 Pro on iOS 27.0.1 with the phone set to Spanish. Check opening AMK, tapping Owl, and tapping Emoji separately in Notes and WhatsApp. The screenshot confirmed the device and OS. The host app and time of the reported exit remain unconfirmed.

The [GitHub simulator retry](https://github.com/emilliga/adaptive-multilingual-keyboard/actions/runs/43417561806) stopped before assigning a runner. GitHub reported an account payment or spending limit issue. Codemagic could not load the review branch in its build selector. Resume with the `ios-check` simulator workflow once a runner is available, then verify the candidate on the iPhone before distributing it to testers.

### Verification status, 14 November 2026

Tap the source language in Owl to correct automatic detection for the current draft. The override applies until the draft changes or Owl closes. The simulator test exercises French as a manually chosen source and verifies the resulting target choices. On the iPhone, test both directions of French–German with an uncached phrase and test Italian model preparation separately.

Word-translation taps and menu actions now validate the original document and cursor context, as suggestion taps do. Dictionary pack downloads no longer open SQLite eagerly on completion. Retest the first keystroke and immediate typing after accepting a suggestion or translation.

The local Swift syntax and Xcode project structure check and 37 data and localization tests passed. The [latest GitHub simulator check before this follow-up](https://github.com/emilliga/adaptive-multilingual-keyboard/actions/runs/43419407180) recorded no executed steps. Codemagic loaded the simulator workflow but still failed to list the candidate branch. Run the full simulator gate and the iPhone checks before tester distribution. A matching device crash or JetsamEvent is still needed if AMK falls back to the Apple keyboard.
