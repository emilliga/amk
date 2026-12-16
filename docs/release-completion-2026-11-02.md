# Release completion audit — 2 November 2026

## Completed

- Verified live consoles: Android rc17 Alpha active in 178 countries/regions;
  iOS 1.0/build 30 Waiting for Review with automatic release after approval.
- Published the AMK product page, setup/support guide and updated privacy page
  through the existing emilliga/amk-language-packs GitHub Pages repository.
- Corrected Android listing claims to match dictionary downloads, customization,
  favourites, emoji search, local processing and ML Kit telemetry.
- Saved iOS promotional text plus dedicated support and marketing URLs.
- Replaced Google's old privacy destination with the verified GitHub Pages policy.
  Updated Data safety from the obsolete no-collection answer: Diagnostics,
  App interactions and Device or other IDs are collected, non-ephemeral and
  required; SDK usage/diagnostics purpose is Analytics. Identifiers also serve
  app functionality and security/abuse prevention. No app accounts or telemetry
  deletion-request service is provided; on-device data removal remains explained
  in the policy. The existing Families commitment was retained.
- Verified one affected tester is already in the selected list and Mexico is
  targeted. Kept the tester's address out of repository notes. The supplied link
  was the direct store listing, which Console labels Join on Android. Eligible
  users can join through Play directly; the web enrollment page is a useful
  fallback when that route fails. This is a
  likely access issue, not proof of that tester's enrollment/account state.

## Completion gates requiring external evidence

Google submission checkpoint: four intended changes are saved in Publishing
overview (short description, full description, privacy URL and Data safety).
Submit 4 changes and Send changes for review were clicked. Server read-back still
shows Changes not yet submitted for review with quick checks running (up to 11
minutes remaining). Submission activity has no new entry beyond published
submission 5. Therefore no successful review submission or approval is claimed.
Recheck Publishing overview after checks finish and send if still pending.
Managed publishing remains off. No binary/track/tester-list changes were made.

1. Android enrollment: 22 eligible accounts but only 8 opted in. At least four
   more must enroll, and at least 12 must remain continuously enrolled for 14 days.
   Dashboard currently disables Apply for production. Do not substitute sideloads
   or invent enrollment, feedback, engagement or dates.
2. Apple review: wait for Apple's decision. Do not remove the submitted version
   from review merely to change marketing assets. Current iPhone slot has only a
   setup image. Capture actual typing, word translations/history, favourites and
   themes on current devices for the next editable version; use genuine iPad and
   Android tablet captures. Existing build-30 simulator previews include the
   Full Access warning and are unsuitable evidence of downloaded dictionaries.
3. Physical acceptance: both platforms still need recorded device results. Test
   WhatsApp, another messaging app and notes in portrait/landscape: rapid typing,
   accents, deletion/emoji sequences, layouts, dictionary replacements/ambiguity,
   word histories/favourites, emoji scrolling/search/recents, themes, first model
   downloads, offline use and update persistence. Record phone/OS/build, steps,
   expected/actual results and redacted screenshots. Grey band above iOS remains
   unresolved; no phone is controlled in this session.
4. Language quality: obtain fluent-speaker review for representative ambiguous
   and common words across all eight supported languages. Static/source tests
   do not establish semantic approval.
5. Obtain Google review of the corrected Android Data safety disclosure and listing.
   Provider evidence: https://developers.google.com/ml-kit/android-data-disclosure
   and https://developers.google.com/ml-kit/terms . Translation input/output stay
   on device, but SDK diagnostics/usage telemetry includes identifiers and other
   metadata. Do not reuse the rc7 no-collection response without this review.

## Enrollment troubleshooting

Google provides the direct store link as Join on Android; it can work for eligible
accounts without a separate web visit. If it fails, use
https://play.google.com/apps/testing/com.emili.adaptivekeyboard in a
normal browser with the invited Google account. Confirm Become a tester succeeds,
then use the store download link with the same account in Play Store. Internal
test participants must leave internal testing before joining closed testing.
If still blocked, collect the enrollment result, phone/Android version and Play
country privately; inspect account, region and device eligibility. Do not delete
app data or uninstall a working copy as an initial workaround.

Official guidance: https://support.google.com/googleplay/android-developer/answer/9845334

## Validation scope

This session changes public pages and listing/docs only; no application binary
or source behavior changed. Reviewed source, current SDK documentation and live
console status. Three HTML pages parsed and 39 references checked; all local
assets resolve. Git whitespace checks pass. Public product/support pages verified
after deployment, with product page visually inspected. Local loopback preview
was inaccessible from the browser; deployed Pages was used instead. Native tests
were not repeated for documentation-only changes.

## Tester access follow-up — 2 November 2026

Investigated a Germany-based tester's URL-not-found and App not available screens.
Live Console confirmed rc17 Alpha active, Germany targeted, and the confirmed
account absent from the selected AMK owner testing list. Added the one confirmed
account; retained and compared all 22 existing entries. The single-entry editor
retained validation errors, so a fresh editor and complete 23-entry CSV were used.
Saved successfully, refreshed Console, reopened the list and verified the added
account and all 23 saved entries. No account addresses or CSVs are committed.

Tester must retry using the confirmed Google account in browser and Play Store;
allow Google propagation time, join the test and install. Eligibility is now
verified, but this friend's successful enrollment/install remains unconfirmed.
No binary, country targeting or other track configuration was changed.
