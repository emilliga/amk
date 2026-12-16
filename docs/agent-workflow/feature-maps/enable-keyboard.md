# Enable and select AMK

The user installs AMK, enables it as a system keyboard and selects it in a text field.

## Sub-features
- `enable-android`: AMK setup → **Open keyboard settings** → enable AMK (the system trust warning appears).
- `select-android`: choose AMK with the system keyboard picker.
- `enable-ios`: Settings → General → Keyboard → Keyboards → Add New Keyboard → AMK. Full Access is optional and only needed for online features.
- `first-run`: the AMK app shows language selection and the tutorial (**Replay tutorial** in setup).

## How to get to it (user POV)
- **Android:** open the AMK app, then tap **Open keyboard settings** (it opens `Settings.ACTION_INPUT_METHOD_SETTINGS`).
- **iOS:** open the AMK app; it guides the user to Settings. The keyboard is then chosen with the globe key in any text field.

## Driving it
**Android (Pixel 9 Pro or emulator):**
```text
adb devices                                   # confirm the exact device is listed and authorized
adb shell ime list -s                         # AMK must appear after installation
adb shell ime enable com.emili.adaptivekeyboard.preview/com.emili.adaptivekeyboard.AdaptiveIme
adb shell ime set    com.emili.adaptivekeyboard.preview/com.emili.adaptivekeyboard.AdaptiveIme
adb shell settings get secure default_input_method   # proof: prints the AMK id
```
Also run the user path once, through the **Open keyboard settings** button, and take a screenshot (`adb exec-out screencap -p > evidence/enable.png`). `ime enable` skips the system warning that real users see.

**iOS (Mac):** `AMKSetupUITests.testAMKExtensionCanBeSelectedAndTypeWithoutFullAccess` drives the Settings path, then types into `keyboard-test-input` with `amk-key-h`.

**Proof:** the default input method (Android) or the extension's keys in the test field (iOS), plus a screenshot.

## Gotchas
- The Store and Preview builds have different application IDs and signers. Installing one over the other is impossible, and uninstalling deletes personal words: **ask the owner first**.
- `ime set` changes the user's keyboard. Afterwards, restore the previous default (`settings get` before, `ime set <previous>` after).
- Labels come from `SetupActivity.java` as of 25 Nov 2026; confirm them on the first live run.
