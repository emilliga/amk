# AMK Plus after 30 cloud phrases: behaviour and test

Owner decision, 28 Nov 2026, corrected the same day: "keep it out of the app UI until the
users reach the 30 cloud translation limit, then make it visible as it is now but only for
users that have crossed the threshold, still give them all amk access but now showing the amk
plus buttons in the keyboard menu and main menu."

A snapshot of the earlier state is kept as branch `archive/amk-plus` and tag
`amk-plus-archive-2026-11-28` (`725116f`).

## Behaviour

| Before 30 phrases this month | From the 30th phrase this month |
|---|---|
| Nothing about AMK Plus anywhere: no entry under Done, no keyboard row, no countdown notes | The AMK Plus entry under Done and the AMK Plus row in the keyboard menu show, exactly as before |
| Full cloud access | Still full access. With plus-for-all on the gateway, nobody is blocked or downgraded at 30 (Plus fair use 1,500 a month) |

- **The count.** Owl cloud phrases used this month, whatever the tier. It comes from the
  gateway's own counter (`owl-quota/<month>-user-<uid>-phrases`): `used` in the `/session`
  reply, and the `X-AMK-Used` header on each successful `/translate`. Failed translations give
  their phrase back and don't count; dictionary-note lookups never count (D4).
- **Older gateways.** If the gateway doesn't send `used` (revision 00004 and earlier), the apps
  derive it as allowance minus remaining (30 free, 1,500 Plus).
- **Rule.** `CloudPolicy.showPlus` (Android) and `CloudSession.showPlus` (iOS): `used >= 30`
  before the reset day, or a store purchase on the device.
- **Assumption: per month, not lifetime.** This is the same period as the free limit. After the
  gateway's reset day (Pacific time), AMK Plus hides again until the user passes 30 again. A
  lifetime rule would need a new stored counter; say if you want it.
- **Reinstalls.** Android Delete my data or a reinstall gives a new install ID, so the count
  starts again. iOS keeps the count for the same App Store download.
- **Android cloud switch.** "Allow cloud translation" is in the app's main menu. It used to be
  only on the AMK Plus screen, which is hidden before 30.

## Gateway setting for "all access"

`AMK_PLUS_FOR_ALL_UNTIL` is **not deployed**. Live revision `amk-owl-beta-00004-n84` (100% of
traffic, checked 28 Nov) has `AMK_TESTER_PLUS_UNTIL=2027-01-31T23:59:59Z`. That revision was
built before plus-for-all and the `used` count existed, so it needs a rebuild.

- **Who is Plus today:** closed testers on Android and TestFlight, through the tester switch.
- **Who is free:** App Store downloads, stopped at 30.

Deploy command, after this branch is merged, from a checkout of that main. Owner's yes needed.
It keeps every other setting and moves traffic:

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256>' -PlusForAllUntil '2027-01-31T23:59:59Z' -Apply
```

**Effect:**
- Every session is tier Plus, App Store included, at 1,500 phrases a month.
- So are App Store 1.0.1's legacy trial codes.
- Real purchases keep their own tier.
- The gateway sends `used`.
- The setting ends by itself on the date (at most a year ahead; the date is a suggestion, so
  choose another if you like).
- The shared budgets still cap total spend: 400,000 characters a month and 15,000 a day, plus
  Google's 15,000 a day. See `docs/monetization-plan.md` §8.
- Founder Plus stays off (not set).

## Automated checks

- **Gateway:** `subscriptions.test.mjs`, "used phrases …". Under plus-for-all, phrases 1–31 all
  succeed, with `X-AMK-Used` 1…31. A failed translation doesn't count. The session reports
  `used`, and the next month starts at 0. Without plus-for-all, a free user is counted the same
  way and stopped at 30.
- **Android:** `KeyboardFeaturesTest`. Hidden for -1…29 used, shown at 30 and above, stale after
  the reset day, a purchase always shows, and the derivation for older gateways.
- **iOS:** `AMKCoreTests.testPlusShowsOnceThirtyCloudPhrasesAreUsedWhateverTheTier`. Same cases;
  needs a Mac or Codemagic.

## Device test (pending, synthetic text only)

1. **Install and enable.** Install the rc41 store build on the Pixel 9 Pro (`adb devices`
   first). Turn on Allow cloud translation in AMK.
2. **Before 30.** No AMK Plus under Done, and no AMK Plus row in the keyboard menu.
3. **Send 30 phrases.** Translate 30 synthetic phrases through the cloud ("frase de prueba 1" …
   "30"). Use targets the on-device model can't do, or long-press a language. A phrase the
   on-device model translates never reaches the gateway and doesn't count.
4. **At 30.** AMK Plus shows under Done and in the keyboard menu, as before.
5. **Past 30.** Phrase 31 and later still translate. This holds on the current gateway too,
   because testers are Plus through the tester switch. An App Store test needs the
   plus-for-all deploy.
6. **Restore.** Restore the default keyboard afterwards.
