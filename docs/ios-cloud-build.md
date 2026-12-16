# Store status verified - 20 October 2026

Google Play now shows RC11 under Changes in review; quick-check progress is no
longer displayed. Approval and closed-tester availability remain pending.
The signed-in Apple developer account has an Apple Developer Program membership
with renewal on 20 October 2027. Membership activation is no longer the blocker
for that account. App Store Connect presents its Terms of Service acceptance
screen; the account holder must review/accept it before app setup can proceed.
No agreement was accepted by the agent and no signing or TestFlight upload was
performed. The current app-record/TestFlight state could not be inspected past
that agreement. Existing verified iOS compilation and 14 passing core tests
remain the latest recorded build evidence. Confirm the intended publishing team,
then finish App Store Connect, signing/profiles and the TestFlight workflow.

# Build and upload AMK iOS from Windows

AMK is a native Swift/UIKit application, with a separate keyboard extension.
GitHub Actions runs Xcode on a disposable macOS runner; no local Mac or Expo is required.

## Build without Apple credentials

Open Actions > iOS build and tests > Run workflow on main. The workflow also
runs for relevant pushes and pull requests. It compiles the app/extension and
runs AMKCoreTests in an available iPhone Simulator. Logs and xcresult bundles
are retained for seven days. This does not produce an installable signed IPA.
Simulator success does not establish physical iPhone behavior or memory limits.

## Apple setup required before TestFlight

1. Enroll in the Apple Developer Program and access App Store Connect.
2. Register explicit identifiers `com.emili.amk` and `com.emili.amk.keyboard`
   under the same team. Confirm ownership/availability before issuing profiles.
3. Create an iOS App Store Connect app record for `com.emili.amk`.
4. Obtain an Apple Distribution certificate with its private key, exported as
   a password-protected P12. Create separate App Store distribution provisioning
   profiles for the app and extension, using that certificate. These can be
   prepared through the Developer portal with a CSR generated on Windows; a
   local Mac is not inherently required.
5. Obtain an App Store Connect API key authorized to upload builds. The Account
   Holder may need to enable API access first. Keep the downloaded P8 private.
6. Add the following GitHub Actions repository secrets through Settings >
   Secrets and variables > Actions. Do not paste credentials into chat or Git.

| Secret | Value |
| --- | --- |
| `APPLE_TEAM_ID` | Ten-character Apple developer team identifier |
| `IOS_DISTRIBUTION_P12_BASE64` | Base64 of password-protected distribution P12 |
| `IOS_DISTRIBUTION_P12_PASSWORD` | Password for that P12 |
| `IOS_APP_PROFILE_BASE64` | Base64 of app App Store distribution profile |
| `IOS_KEYBOARD_PROFILE_BASE64` | Base64 of keyboard App Store distribution profile |
| `ASC_KEY_ID` | App Store Connect API key ID |
| `ASC_ISSUER_ID` | Issuer ID for the API key |
| `ASC_PRIVATE_KEY_BASE64` | Base64 of the downloaded API private key P8 |

Base64 is encoding, not encryption. Store these values only as secrets. Grant
the upload key the least privileges supported for this app. Anyone allowed to
change a workflow that receives these secrets could use them, so restrict write
access and review workflow changes. The initial simulator workflow needs none
of these credentials. No Apple credentials have been configured by this commit.

## Upload

Run Actions > iOS TestFlight upload on main with an unused integer build number
of at least 13, greater than previous Apple uploads. It first runs the simulator
check, then installs credentials in a temporary keychain, validates the two
profiles, archives Release, exports a signed IPA, validates it and uploads it.
Both app and extension use the same supplied build number.

Signing configuration is patched only in the runner checkout and restored in a
finally block. Profiles, keychain, private key, archive and IPA are temporary;
the signing job publishes no build artifacts or credentials. Runner teardown
removes remaining files even if the process is killed before cleanup completes.

After Apple processes the build, complete any export compliance questions and
TestFlight setup in App Store Connect. External testing can require Beta App
Review. TestFlight upload does not submit the app for public App Store review.
Validate first-use dictionary extraction, extension memory, portrait/landscape,
language selection, suggestions, translation replacement, emoji, Undo and `_`
on a physical iPhone before requesting public release.

## Initial state, 19 October 2026

Cloud workflows committed. Xcode 26.6 successfully compiled the app and keyboard;
all 14 XCTest cases passed in run 39241155352 at source commit 2cbd3a8.
The initial Windows line endings and UIKit editing-name collision were fixed.
Signed archive, Apple validation/upload and physical iPhone tests remain pending
until Apple account/signing setup is available.
