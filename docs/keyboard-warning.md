# Keyboard activation explanation — 16 October 2026

Android owns the warning shown when enabling a downloaded keyboard. AMK cannot
customize that system text. See the Android SettingsLib implementation:
https://android.googlesource.com/platform/frameworks/base/+/master/packages/SettingsLib/src/com/android/settingslib/inputmethod/InputMethodPreference.java

SetupActivity now explains the warning immediately before Open keyboard settings,
with a Privacy information button that opens the existing local policy. It states
that keyboards handle typed text, AMK suggestions run locally, the app has no
Internet permission or typing history, personal words/reports require explicit
saving, report sharing requires export, and password-field suggestions are off.
It does not claim the keyboard cannot access passwords or ask users to disregard
Android's warning. Existing activation buttons and system warning are unchanged.

Validation: all Android Java sources compile with javac --release 8 against API
36; git diff --check passes. This is a source change for the next app update;
no new APK/AAB was published and RC7 remains the version under Play review.
Phone layout validation is pending because the local emulator cannot boot.

Added the one newly supplied tester to the existing AMK owner testing list.
Console now shows 8 eligible accounts. This shared list is selected for both
AMK internal and closed testing. Actual closed enrollment is not established;
the owner will provide more email addresses later. No tester emails are stored
in this repository and no invitations were sent.
