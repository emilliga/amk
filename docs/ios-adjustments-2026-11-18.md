# iOS translation and download adjustments — 18 November 2026

Source changes following the owner's successful build 43 phrase-translation test.
No new TestFlight release or public registration flow is included.

- Selecting a phrase target inserts a successful translation immediately. The
  enabled language row stays visible with the translated language first. Existing
  document identity/context checks reject results after typing or changing fields.
  The active phrase's original and translated variants stay in memory, so returning
  to an already displayed language needs no request. Editing the draft, closing
  Owl or correcting its source discards these variants.
- The separate visible Translate with Google caption is removed. Target actions
  retain that accessibility label. The official, unmodified attribution badge is
  transparent, uses its supplied white variant on dark surfaces, and sits beside
  the eye in the toolbar. See Google's [attribution requirements](https://cloud.google.com/translate/attribution).
- The main menu no longer has a phrase activation item. Existing saved tester
  credentials continue working. Internal beta setup/recovery is available from
  Owl when a code is missing/rejected. Public automatic device registration and
  abuse controls remain required before a public release; no shared code is bundled.
- Done repeats the completion animation while selected dictionaries have queued
  or running main-app downloads. Taps dismiss once downloads settle. With no
  pending downloads, the usual single cycle or tap remains. Failed transfers
  release the animation rather than trapping the user.
- Pack downloads are serialized within each process. Hashing/unpacking release
  temporary chunks promptly, and progress updates occur once per percentage.
  This reduces avoidable memory pressure; it does not establish the cause of the
  reported keyboard exits. App and extension remain separate processes.
- Dictionary panels remove the repeated English-source prefix. Editorial and
  cached translations take priority; Apple models translate other notes locally.
  Successful translations are shared with the app through the App Group cache.
  When local translation is unavailable, the owner's approved Google fallback
  uses the authenticated gateway and existing quota. Successful full notes and
  individual long-note chunks are cached with provider metadata. Panel refreshes
  share in-flight requests instead of charging for the same note twice. Failures
  show one localized unavailable status. Google covers the eight AMK languages;
  installed Apple models determine other local language coverage.

## Checks and remaining acceptance

Windows Swift syntax, four-target project/plist/scheme validation and seven
localization tests passed. The [final native run](https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6afdbbfed133a39c4a12b9d8)
compiled source `ed97b86` with Xcode 26.5 and passed all 58 unit tests and all
three UI tests. Coverage includes dictionary status presentation, Unicode-safe
chunks, cache provenance, shared requests, pack hashing and repeated phrase
switching with language order. The word-switching test waits for the refreshed
Hola row before tapping French; stale actions continue rejecting changed drafts.

Build 44 is now Testing in AMK RC12 Internal. The owner enabled Codemagic billing
after initially choosing to wait for free minutes. Signed run 66 passed the same
58 unit and three UI tests, exported the IPA and uploaded it successfully. Apple
processing, group assignment and saved tester instructions are verified. See
[build 44 release notes](ios-1.0.1-44.md) for source and pipeline hash. Chrome
blocked the artifact download; the owner was asked to retrieve the IPA. Local
archive inspection, two hash-verified copies and full delivery closeout remain
pending. No duplicate build is needed. Apple's SDK notice is advisory now;
Xcode 27/iOS 27 SDK becomes required for uploads starting April 2027.
Google dictionary fallback is approved by the owner: after local translation is
unavailable, translate dictionary-source notes through the existing authenticated
gateway and shared tester quota. Cache successful results and provider metadata
on device; show the official badge adjacent Google-translated dictionary notes.
Full Access is required in the keyboard. Public no-code onboarding remains a
separate backend follow-up; the current tester's saved credential is retained.

Physical iPhone acceptance: translate a non-reviewed phrase in WhatsApp and Notes,
switch targets twice, type during a request, move the cursor/change fields, and
check the badge beside the eye on light/dark/custom palettes. Select several
missing dictionaries, press Done, verify repeated cycles and blocked tap dismissal
while downloading, then normal dismissal after success/failure. Repeat with all
packs installed and Reduce Motion enabled. On a non-English phone, open an
uncached word's meanings and etymology with Apple models missing, verify Google
fallback and attribution, then revisit offline to check the cache. Verify that
network/allowance failures show a localized unavailable status without replacing
content with untranslated English. Reproduce any exit with a matching
AMKKeyboard crash/Jetsam report before attributing it to download RAM usage.
