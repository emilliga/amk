# AMK Plus: monetization plan

Status: **approved by the owner; implemented on branch `claude/subscriptions-ed1008`, 23 November
2026, not deployed or released.** No store products, agreements or store settings have been
created or changed. The security session's review changes are applied: 1-hour tokens, a server
challenge for Play Integrity, a date-based end for legacy codes, separate free and Plus pools, and
webhooks in their own services. See section 8.
Legal items are in [legal-checklist.md](legal-checklist.md).

Owner decisions already taken: 30 free cloud phrases per month; Android gets the same
cloud phrase translation as iOS; Plus has a fair-use ceiling of 1,500 phrases / 60,000
characters per month.

## 1. Product

| | Free | AMK Plus |
|---|---|---|
| Offline dictionaries, word chips, personal words | Unlimited | Unlimited |
| On-device phrase translation (Android ML Kit, iOS Apple Translation) | Unlimited | Unlimited |
| Cloud phrase translation (Google NMT through the AMK gateway) | **30 phrases / month**, 1,000 characters per phrase, 6,000 characters / month | **1,500 phrases / 60,000 characters / month** (fair use) |
| Price | €0 | **€2.99 / month**, auto-renewing |

- Offline features are never limited and never gated behind Plus. This keeps the free app
  useful and keeps App Review/Play policy simple (no feature removed from existing users).
- The free 6,000-character ceiling is a safety net, not a second message: a normal 30-phrase
  month uses about 1,800 characters. Without it, 30 phrases of 1,000 characters would cost
  $0.60 per free user.
- Counters reset at the start of each calendar month (US Pacific time, as the gateway does
  today). The app shows the reset date in the user's locale.
- Plus users who reach the fair-use ceiling see "You've reached this month's fair-use limit.
  Offline and on-device translation still work. Cloud translation resumes on 1 Dec." No
  automatic upsell, no extra purchase.
- No family sharing (cost scales per user), no annual plan at launch. An annual plan can be
  added to the same group/subscription later without migration.

### Identical SKU on both stores

| | App Store Connect | Google Play Console |
|---|---|---|
| Container | Subscription group **AMK Plus** (reference name `amk_plus`) | Subscription, product ID **`amk_plus`** |
| Product | Auto-renewable subscription, product ID **`amk_plus_monthly`**, duration 1 month, level 1 | Base plan ID **`monthly`**, auto-renewing, billing period 1 month |
| Display name | AMK Plus | AMK Plus |
| Description (localise to en/es/de/fr/it/hu/pt) | "More cloud phrase translations every month. Offline dictionaries stay free." | same text |
| Price | €2.99 (euro storefronts); Apple's equalised tiers elsewhere | €2.99 (EUR); Play's local price conversion elsewhere, rounded |
| Grace period | Billing Grace Period on, 16 days | Grace period 7 days, then account hold 30 days |
| Family sharing | Off | n/a |

The gateway treats `ios:amk_plus_monthly` and `android:amk_plus/monthly` as the same
entitlement, `plus`. Both apps use the same wording, benefits table and paywall layout.

## 2. Promotions (€1.99)

The regular price stays €2.99 at all times. €1.99 is delivered as **targeted or
first-period offers**, never as a temporary cut of the regular price. This is what makes
"frequent" €1.99 promotions compatible with the EU reference-price rule (section 6 and
[legal checklist §5](legal-checklist.md#5-price-reduction-rules-omnibus--pangv-11)).

### Apple

| Offer | Who sees it | Configuration | Server work |
|---|---|---|---|
| **Introductory offer** | New subscribers to the group, once per Apple Account | Pay as you go, €1.99 for 1 month | None. StoreKit 2 `Product.SubscriptionInfo.isEligibleForIntroOffer` decides what the paywall shows |
| **Promotional offer** `promo_199` | Current or lapsed subscribers the gateway selects (e.g. after a downgrade survey, or a campaign tag) | Pay as you go, €1.99 for 1 month (up to 3 months for retention) | Gateway signs a JWS with the In-App Purchase key using the App Store Server Library's `PromotionalOfferV2SignatureCreator`; app calls `purchase(options: [.promotionalOffer(_:compactJWS:)])` |
| **Offer codes** `code_199` | Anyone with a code (newsletter, partners, schools) | One-time-use codes or custom codes (e.g. `AMKSPRING`), €1.99 for 1 month, eligibility new + lapsed | None; app calls `AppStore.presentOfferCodeRedeemSheet` from Settings → "Redeem code" |
| **Win-back offer** `winback_199` | Lapsed subscribers (configurable: paid ≥ 1 month, lapsed 1–6 months), iOS 18+ | €1.99 for 1 month; promote in the App Store | None for App Store-placed offers; the app reads `Message` / win-back eligibility via StoreKit 2 |

Apple limits: one introductory offer per group per account; up to 10 active promotional
offers per subscription; win-back offers need an approved subscription first.

### Google Play

| Offer (ID) | Eligibility | Phases |
|---|---|---|
| `intro-199` | **New customer acquisition**: never had this subscription | 1 × discounted recurring: €1.99 for 1 billing period |
| `winback-199` | **Developer determined**, tag `winback` | 1 × €1.99 for 1 period. The app only offers it when the gateway says the user's last subscription lapsed ≥ 30 days ago |
| `promo-199` | **Developer determined**, tag `promo` | 1 × €1.99 for 1 period, for campaigns the gateway enables by date window |
| Promo codes | Code holders | Play subscription promo codes grant a **free trial period** (not a price). Use them sparingly (press, testers); €1.99 campaigns use `promo-199` |

Upgrades/re-subscribes use `BillingFlowParams.SubscriptionUpdateParams` only if an annual
plan is added later.

### Promotion calendar rules

1. Intro (€1.99 first month) and win-back are always on. They are not "price reductions"
   announced to the public; they are first-period terms shown with the regular price
   ("€1.99 for the first month, then €2.99/month").
2. Code and promotional-offer campaigns run as often as wanted, but marketing copy never
   shows a strike-through €2.99 or "33 % off" unless €2.99 was the only price charged to the
   general public in the 30 days before the campaign. Default copy: "Your first month for
   €1.99" / "Come back for €1.99".
3. A public store-wide sale (Apple/Google scheduled price change to €1.99) is **not** used.
   If ever used, it must be followed by ≥ 30 days at €2.99 before any new "reduced from"
   claim.
4. Each campaign is logged in this file (start, end, offer ID, channel) so the 30-day history
   can be shown if challenged.

## 3. Net revenue per subscriber

Store prices include VAT. Apple (Small Business Program) and Google (all subscriptions) take
15 % of the price **excluding VAT**. The stores are merchant of record and remit VAT.

| Storefront | VAT | €2.99 excl. VAT | **Net €2.99** | €1.99 excl. VAT | **Net €1.99** |
|---|---|---|---|---|---|
| Germany | 19 % | 2.51 | **2.14** | 1.67 | **1.42** |
| France | 20 % | 2.49 | **2.12** | 1.66 | **1.41** |
| Spain | 21 % | 2.47 | **2.10** | 1.64 | **1.40** |
| Italy | 22 % | 2.45 | **2.08** | 1.63 | **1.39** |
| Portugal | 23 % | 2.43 | **2.07** | 1.62 | **1.38** |
| Hungary | 27 % | 2.35 | **2.00** | 1.57 | **1.33** |

Without the Small Business Program Apple takes 30 % in year 1 (net ≈ €1.76 in Germany);
enrolment is a [legal checklist](legal-checklist.md#1-store-agreements-tax-and-banking) item.
Income tax and social charges come out of these figures.

### Cost per user (Google NMT $20 / 1M characters, €1 ≈ $1.15)

| User | Characters / month | Cost | Margin at €2.99 (DE) | Margin at €1.99 (DE) |
|---|---|---|---|---|
| Free, typical (30 × 60 chars) | 1,800 | $0.04 (€0.03) | n/a | n/a |
| Free, ceiling | 6,000 | $0.12 (€0.10) | n/a | n/a |
| Plus, typical (15 phrases/day) | 27,000 | $0.54 (€0.47) | **€1.67** | **€0.95** |
| Plus, fair-use ceiling | 60,000 | $1.20 (€1.04) | **€1.10** | **€0.38** |

Google's first 500k characters per month are credited ($10), and Cloud Run + Firestore add
about $15–60 per month in total. A Plus subscriber is profitable at the ceiling even on a
promotion; about 20 free users at the ceiling cost the margin of one typical subscriber, so
the free cap is the main cost lever, as the project breakdown concluded.

The gateway's current beta limits (400k characters shared per month, 15k per day) are
replaced by a **monthly budget** (`AMK_MONTHLY_BUDGET_CHARS`, start at 15M ≈ $300). At 80 %
the gateway raises an alert; at 100 % it stops free cloud translation first, then Plus. The
existing kill switch stays.

## 4. Free-cap UX

Companion app (iOS) / Settings (Android):

- **Cloud translation card:** "Cloud translations: 12 of 30 left this month · resets 1 Dec".
  Plus users see "AMK Plus · fair use 1,500 per month". The counter comes from the gateway
  (`X-AMK-Remaining` / `X-AMK-Reset` on every response), cached in the App Group /
  SharedPreferences. Never estimated on the device.
- **Keyboard chip at 5 left:** small grey note under the translation: "5 cloud translations
  left this month". Shown once per day.
- **At 0:** the phrase is translated on the device if a model is installed; otherwise the
  chip says "Monthly cloud limit reached. Offline translation still works. Open AMK to get
  AMK Plus." No modal, no blocking, no sound. The keyboard never shows prices or purchase
  buttons (extensions cannot buy; it also avoids review issues).
- **Paywall (companion app / Android activity):** title "AMK Plus", the benefits table,
  price from StoreKit/Play (`displayPrice` / `formattedPrice`, never hard-coded), offer line
  if eligible ("€1.99 for the first month, then €2.99/month"), auto-renew disclosure
  ("Renews monthly until cancelled. Cancel at least 24 hours before renewal in your Apple
  Account / Google Play settings."), buttons **Subscribe**, **Restore purchases**,
  **Redeem code** (iOS), links **Terms**, **Privacy**, **Manage subscription**
  (`AppStore.showManageSubscriptions` / Play subscription deep link), and the
  "Translated by Google" attribution.
- **States:** grace period and account hold show "Payment problem. Update your payment
  method to keep AMK Plus" with a link to the store; refunded/revoked purchases fall back to
  Free silently at the next session refresh.

## 5. Entitlement architecture

To be confirmed with the security project (`amk-security`), which owns token design,
per-user rate limits and key storage. Shared note: `revenue-entitlement-design.md` in the
session notes folder.

**Pseudonymous user ID (`uid`).** No account, no email.
- iOS: `uid = HMAC(key, "amk-download-v1:" + receiptType + ":" + appTransactionId)`, the
  derivation already in `services/phrase-translation/trials.mjs`. Existing trial users keep
  their counters. `appTransactionId` is stable per Apple Account across reinstalls, so the
  free cap can't be reset by reinstalling.
- Android: the app creates a random 32-byte install ID; `uid = HMAC(key, "amk-install-v1:" +
  installId)`. The gateway accepts it only with a Play Integrity verdict
  (`PLAY_RECOGNIZED`, `LICENSED`, `MEETS_DEVICE_INTEGRITY`) whose `requestHash` binds the
  install ID. Reinstalling resets the free cap; at ≤ €0.10 per reset this is accepted.
- Purchases are tied to `uid`: iOS `appAccountToken` = UUID derived from `uid`; Play
  `setObfuscatedAccountId(uid)`. Restoring on a new device re-links by original transaction
  ID / purchase token.

**Gateway routes** (`services/phrase-translation`):

| Route | Input | Output / effect |
|---|---|---|
| `POST /session` | iOS: `appTransaction` JWS, optional signed `transaction` JWS. Android: `installId`, Play Integrity token, optional `purchaseToken` | Short-lived access token `v2.<payload>.<mac>` (payload `{uid, tier, exp, kid}`, ~24 h), plus `remaining`, `resetOn` |
| `POST /translate` | Bearer access token (or legacy trial code → `free`) | Unchanged response, plus `X-AMK-Remaining` / `X-AMK-Reset` headers |
| `POST /offers/apple` | Access token, product + offer ID | Promotional-offer compact JWS, only if the gateway's eligibility rule allows it |
| `POST /apple/notifications` | App Store Server Notifications v2 `signedPayload` | Verified with `SignedDataVerifier` (already a dependency); updates `entitlements` |
| `POST /google/rtdn` | Pub/Sub push (OIDC token from the push service account) | Verifies the JWT, calls `purchases.subscriptionsv2.get`, acknowledges new purchases, updates `entitlements` |

**Firestore:**
- `entitlements/{ios-<originalTransactionId> | android-<sha256(purchaseToken linkedPurchaseToken chain)>}`:
  `uid`, `product`, `state` (`active`, `grace`, `hold`, `expired`, `revoked`), `expiresAt`,
  `environment`, `updatedAt`. `uids/{uid}` points to the current entitlement.
- Quota documents next to today's: `owl-quota/{month}-user-{uid}` (characters) and
  `owl-quota/{month}-user-{uid}-phrases` (count), checked against the tier's limits in the
  same atomic commit `reserve()` already uses.
- `/session` re-reads the entitlement, so a refund or expiry takes effect within one token
  lifetime; `REFUND`/`REVOKE` notifications also mark `uids/{uid}` so the next `/translate`
  is charged as Free immediately.

**Migration:** iOS builds ≤ 49 keep sending permanent trial codes; the gateway treats them as
`free` (30 phrases) until an announced cut-off, then rejects them. Today's beta testers move
to Free unless the owner issues them Plus offer codes.

**Libraries:** StoreKit 2 (iOS 16 deployment target); **Play Billing Library 9.1.0** (18 June
2026; needs targetSdk 35 or higher, and AMK targets 36. Version 7 can no longer be used for updates after
31 Aug 2026, and version 8 until 31 Aug 2027). Google groups resolve only from Google Maven
(`settings.gradle`), and every artifact is checked by `gradle/verification-metadata.xml`. Play Integrity API 1.4.0 (Standard requests), App Store Server
Library 3.x (already pinned), Google APIs called with the Cloud Run service identity
(already used for Firestore and Translation).

## 6. Owner steps (click by click)

Do these after the [legal checklist](legal-checklist.md) items 1–2 are done. Store UIs move
around; if a label differs, look for the same words nearby.

### A. App Store Connect

1. **Agreements:** appstoreconnect.apple.com → **Business** → **Agreements** → *Paid Apps* →
   **View and Agree to Terms**. Then in the same page complete **Tax Forms** and **Bank
   Accounts** until the Paid Apps status shows *Active*.
2. **Small Business Program:** developer.apple.com/app-store/small-business-program →
   **Enroll** → sign in → confirm associated developer accounts → submit. Wait for the
   approval email (15 % starts the month after approval).
3. **Subscription group:** Apps → **AMK** → sidebar **Monetization → Subscriptions** →
   **Subscription Groups +** → Reference name `amk_plus` → **Create**. Under the group,
   **Localization +** → add display name "AMK Plus" for en, es, de, fr, it, hu, pt.
4. **Subscription:** in the group, **Create** → Reference name `AMK Plus Monthly`, Product ID
   `amk_plus_monthly` → **Create**. Set **Subscription Duration** = 1 month. **Subscription
   Prices → Add Subscription Price** → country *France* (or your home storefront) → €2.99 →
   **Next** → review the equalised prices → **Confirm**. **Availability** → all countries
   where AMK is available. **Localization +** → display name "AMK Plus" + description from
   section 1, each language. **Review Information** → screenshot of the paywall (from a
   TestFlight build) + review note "Opens from AMK app → Cloud translation → AMK Plus".
   **Family Sharing** off. **Save**.
5. **Billing Grace Period:** Monetization → Subscriptions → **Billing Grace Period** →
   **Set up** → 16 days → *All renewals* → **Turn on**.
6. **Introductory offer:** subscription `amk_plus_monthly` → **Subscription Prices → View
   all Subscription Pricing → Set up Introductory Offer** → all countries → start today,
   no end date → **Pay as you go**, 1 month → price €1.99 (equalised) → **Confirm**.
7. **Promotional offer:** subscription → **Promotional Offers +** → Reference name
   `promo_199`, Offer identifier `promo_199` → **Pay as you go**, 1 month, €1.99 →
   **Confirm**.
8. **Offer codes:** subscription → **Offer Codes +** → Reference name `code_199` → customer
   eligibility *New, Existing (expired)* → **Pay as you go**, 1 month, €1.99 → create; then
   **Create Codes** → *Custom code* (e.g. `AMKSPRING`, limit, expiry) or *One-time use codes*
   (quantity). Download one-time codes into the password manager, not the repo.
9. **Win-back offer** (after the subscription is approved): subscription → **Win-Back
   Offers +** → Reference name and Offer ID `winback_199` → eligibility: paid ≥ 1 month,
   lapsed 1–6 months, wait 2 months between offers → €1.99, 1 month → priority *Normal* →
   **Promote** on → upload the 1024 × 1024 offer image → **Confirm**.
10. **In-App Purchase key:** **Users and Access → Integrations → In-App Purchase** →
    **Generate In-App Purchase Key** (name `amk-gateway-iap`) → **Download** the `.p8` once
    into the password manager; note the **Key ID** and the **Issuer ID** at the top. Do not
    copy it into the repo or the DAPS folder. Later store it as a Secret Manager secret
    (step C4).
11. **Server Notifications:** Apps → AMK → **App Information** → **App Store Server
    Notifications** → Production Server URL **Edit** →
    `https://<gateway host>/apple/notifications`, **Version 2** → **Save**; repeat for
    Sandbox Server URL with the same URL.
12. **Sandbox testers:** Users and Access → **Sandbox → Test Accounts +** → create one tester
    per test device (use `+` aliases of your email).
13. Submit the subscription together with the first app build that contains the paywall
    (the app version page → **In-App Purchases and Subscriptions** → **+** → select
    `amk_plus_monthly`).

### B. Google Play Console

1. **Payments profile:** play.google.com/console → **Settings → Payments profile** → create
   or link the merchant profile (legal name, address, bank, tax info) → **Save**. Wait until
   the account shows *Merchant account: active*.
2. **Subscription:** select **AMK** → **Monetize with Play → Products → Subscriptions** →
   **Create subscription** → Product ID `amk_plus`, Name "AMK Plus" → **Create**. Add
   **Benefits** (up to 4 lines from the section 1 table) and the description → **Save**.
3. **Base plan:** **Add base plan** → Base plan ID `monthly` → *Auto-renewing* → Billing
   period *Monthly* → Grace period *7 days* → Account hold *30 days* → Resubscribe *Allow* →
   **Set prices** → select all countries → **Set price** €2.99 → **Update** → **Save** →
   **Activate**.
4. **Offers:** in base plan `monthly` → **Add offer**:
   - `intro-199` → Eligibility *New customer acquisition → Never had this subscription* →
     **Add phase** → **Discounted recurring payment**, 1 billing period, €1.99 → **Save** →
     **Activate**.
   - `winback-199` → Eligibility **Developer determined** → Tags `winback` → phase
     discounted recurring, 1 period, €1.99 → **Save** → **Activate**.
   - `promo-199` → **Developer determined** → tag `promo` → same phase → **Activate**.
5. **Promo codes** (only for free-trial codes): **Monetize with Play → Products → Promo
   codes** → **Create promotion** → *Subscription* → `amk_plus` → duration and code count.
6. **License testers:** **Settings → License testing** → add tester Gmail accounts →
   License response *RESPOND_NORMALLY* → **Save**.
7. **Play Integrity:** **Test and release → App integrity → Play Integrity API** → **Link
   a Cloud project** → choose the gateway's project.
8. **Gateway access to purchases:** **Users and permissions → Invite new users** → the Cloud
   Run service account email → **App permissions → Add app → AMK** → tick *View financial
   data* and *Manage orders and subscriptions* → **Invite user**.
9. **RTDN:** after step C2, **Monetize with Play → Monetization setup → Real-time
   developer notifications** → **Enable** → Topic name
   `projects/<project>/topics/amk-play-billing` → Notification content *Subscriptions,
   voided purchases and all one-time products* → **Send test notification** → **Save**.

### C. Google Cloud (gateway project)

1. **APIs:** console.cloud.google.com → **APIs & Services → Library** → enable *Google Play
   Android Developer API*, *Play Integrity API*, *Cloud Pub/Sub API*, *Secret Manager API*.
2. **Topic:** **Pub/Sub → Topics → Create topic** → ID `amk-play-billing` → **Create** →
   topic → **Permissions → Add principal** →
   `google-play-developer-notifications@system.gserviceaccount.com` → role *Pub/Sub
   Publisher* → **Save**.
3. **Push subscription:** topic → **Create subscription** → ID `amk-play-billing-push` →
   *Push* → endpoint `https://<gateway host>/google/rtdn` → **Enable authentication** →
   service account `amk-rtdn-push@…` (create one with no roles) → audience
   `https://<gateway host>/google/rtdn` → ack deadline 30 s → retry *exponential backoff* →
   **Create**.
4. **Secrets:** **Security → Secret Manager → Create secret** for `amk-session-key` (32
   random bytes, generated in Cloud Shell with `openssl rand -base64 32`), and
   `amk-apple-iap-key` (upload the `.p8`). Grant the Cloud Run service account *Secret
   Manager Secret Accessor* on both. The security project may change this layout.
5. **Budget:** **Billing → Budgets & alerts → Create budget** → project → $50/month → alerts
   at 50/90/100 % to your email.

## 7. Implementation outline (after approval)

1. **Gateway:** `session.mjs` (access tokens, kid-based key rotation), `entitlements.mjs`
   (Apple verification + notifications, Play API + RTDN, Play Integrity decode),
   `quota.mjs` tier limits and phrase counter, `server.mjs` routes and headers. Tests in
   `server.test.mjs` with fake verifiers and the existing fake Firestore `send`: free cap at
   30 phrases and 6,000 characters, Plus at 1,500 / 60,000, legacy code as Free, expiry,
   refund mid-month, grace/hold, replayed and forged notifications, concurrent reservations
   across tiers, RTDN JWT audience/issuer checks.
2. **iOS** (`ios/App`, `ios/Shared`): `Subscriptions.swift` (products, purchase with
   `appAccountToken`, `Transaction.updates` listener, restore via `AppStore.sync`, offer
   code sheet, manage subscriptions), paywall view, session token replacing
   `onlinePhraseTrialCode` in `AMKPreferences.swift`, counter in the companion app,
   keyboard chips in `KeyboardViewController.swift`. StoreKit configuration file for
   XCTest; Codemagic sandbox run.
3. **Android:** Play Billing 9.x + Play Integrity in `build.gradle` (refresh
   `dependencyLocking`), `Subscriptions.java`, `PhraseGateway.java`, paywall activity,
   cloud-translation opt-in next to ML Kit (`LocalTranslation.java` stays the default),
   network-security and Data Safety updates. Native tests for gateway parsing and
   tier display.
4. Privacy notices and store disclosures per the legal checklist, then release notes and
   delivery per `AGENTS.md`.

## 8. Implementation status (23 November 2026)

| Part | Where | Verified |
|---|---|---|
| Gateway sessions, tiers, pools, legacy end date, Apple promo signing | `services/phrase-translation/server.mjs`, `session.mjs`, `entitlements.mjs`, `quota.mjs` | 20/20 Node tests (`server.test.mjs`, `subscriptions.test.mjs`) on Node 22.23.5 |
| Store webhooks (ASSN v2, RTDN) as two services | `services/phrase-translation/webhooks.mjs` | Covered by the same tests; not deployed |
| iOS StoreKit 2, Keychain sessions, paywall, keyboard notes | `ios/App/AppDelegate.swift`, `ios/Shared/KeyboardTranslation.swift`, `AMKPreferences.swift`, `ios/Keyboard/KeyboardViewController.swift` | **Not compiled** (no Mac here); new XCTest `testCloudSessionTokensAndPlusDisplayState` |
| Android Play Billing + Integrity (store flavor), opt-in cloud translation, PlusActivity | `android/store/java`, `android/preview/java`, `src/com/emili/adaptivekeyboard/CloudTranslation.java`, `CloudPolicy.java`, `PlusActivity.java`, `AdaptiveIme.java` | **Not compiled** (no JDK/Android SDK here); new `KeyboardFeaturesTest` checks for field policy and parsing |

Before a release: build iOS on Codemagic and Android with `scripts/build.ps1`; refresh
`gradle.lockfile` for the store flavor (`gradlew dependencies --write-locks`); set
`AMK_PHRASE_TRANSLATION_HOST` and `AMK_CLOUD_PROJECT_NUMBER` for Android builds; update the
privacy notices, App Privacy and Data Safety per the legal checklist (Android cloud translation
is a new data flow); deploy the gateway and webhook services with the new secrets; complete the
store setup in section 6 and test with sandbox / licence testers. iOS client-side promotional
offers (`POST /offers/apple`) are ready on the server but not yet called by the app.

### Closed testing: AMK Plus for every tester (owner decision, 25 November 2026)

The next builds go to closed testing with cloud translation on, and every tester gets AMK
Plus without buying it. The gateway switch `AMK_TESTER_PLUS_UNTIL` (ISO 8601, at most a year
ahead; planned value `2027-01-31T23:59:59Z`) gives tier **plus** until that instant to:

- **iOS** sessions whose AppTransaction environment is `Sandbox` (TestFlight). `Production`
  downloads, including App Store 1.0.1 users, stay on their real tier. The gateway needs
  `AMK_TRIAL_ALLOW_SANDBOX=true` to verify TestFlight downloads at all.
- **Android** sessions, which already need a passing Play Integrity verdict (package, Play
  app-signing certificate, `PLAY_RECOGNIZED`, `LICENSED`, `MEETS_DEVICE_INTEGRITY`). The
  Play app exists only on internal and closed testing until production; the end date stops
  the switch before then. **End it, or set it to the past, before the Android production
  release**, or every Play user gets Plus until the date.

Tester Plus uses the normal Plus caps (1,500 phrases and 60,000 characters per person per
month) inside the Plus pool and the shared budgets, so total spend stays at the beta limits
(400,000 characters a month, about $8). A real purchase keeps its own tier (Family stays
Family). A refresh keeps the TestFlight marker, so tester sessions renew as Plus; after the
date, new and refreshed sessions return to the real tier within one hour (the token
lifetime). Sandbox *purchases* still give Plus only to `AMK_SANDBOX_PLUS_IDS`, so testing
Family invites needs those ids. Tests: `subscriptions.test.mjs` ("the tester switch …").

### AMK Plus for every user (owner decision, 25 November 2026)

"Give all the users the AMK Plus version for now." `AMK_PLUS_FOR_ALL_UNTIL` (planned
`2027-01-31T23:59:59Z`, at most a year ahead) gives tier **plus** to every session until that
instant: App Store `Production` downloads, TestFlight and Android. It also gives Plus to the
permanent trial codes App Store 1.0.1 sends to `/translate`, since that client never opens a
session. Real purchases keep their own tier, every user is held to the Plus caps (1,500
phrases, 60,000 characters a month), and the date ends it without a deploy.

**Budgets.** Everyone is now in the Plus tier, so the free pools no longer apply. The binding
limits are the shared ones: `AMK_MONTHLY_BUDGET_CHARS` (default 400,000, about 6,700 phrases of
60 characters for all users together) and `AMK_DAILY_BUDGET_CHARS` (default 15,000, about 250
phrases a day for everyone), plus the Google project quota of 15,000 characters a day. Spend
stays at about $0–8 a month (the first 500,000 characters are credited). If many people use
Owl, the daily budget runs out early in the Pacific day and users see the temporary limit while
they still have phrases left. Raising it is the owner's call; raise the gateway budgets and the
Google daily quota together. For example, 50,000 a day and 1,500,000 a month costs at most about
$20 a month after the credit. Tests: `subscriptions.test.mjs` ("Plus for all …").

### Founder Plus: the first 92 users (owner decision, 26 November 2026)

"Make AMK Plus free for the first 92 users." With `AMK_FOUNDER_PLUS_LIMIT=92`, the first 92
users who open a session without a purchase keep AMK Plus permanently, at the Plus caps. Only
App Store downloads and Play-attested Android installs count; TestFlight and App Review
(Sandbox) never take a slot. A buyer takes no slot. A founder who buys keeps the purchase tier,
and founder Plus returns if the purchase lapses. Plus-for-all is off (not set). At the Plus
ceiling, 92 founders cost at most 92 × $1.20 ≈ $110 a month. In practice the shared monthly
and daily budgets cap it far below that, at the beta limits. Android reinstalls can take a
second slot; see `docs/gateway-deploy.md`. Tests: `subscriptions.test.mjs` ("founder Plus …").

## 9. Campaign log

| Start | End | Offer ID | Platform | Channel | Notes |
|---|---|---|---|---|---|
| — | — | — | — | — | No campaigns yet |

## 10. AMK Plus Family

Owner request, 25 November 2026. The gateway part is implemented on this branch: seats, invites,
per-member quota and revocation, tested in `services/phrase-translation/family.test.mjs`. The app
screens for managing a family are designed below but not built. Nothing has been created in either
store. **Price: €5.99/month**, decided by the owner on 25 November 2026.

### Product

| | App Store Connect | Google Play Console |
|---|---|---|
| Product | Auto-renewable subscription **`amk_plus_family_monthly`** in the existing **AMK Plus** group, 1 month | Subscription **`amk_plus_family`**, base plan **`monthly`**, auto-renewing |
| Sharing | **Family Sharing on** for this product only. The purchaser (family organiser) plus up to 5 family members. **Once on, it can't be turned off**, so never enable it on `amk_plus_monthly` | Play doesn't share subscriptions with family groups: [Family Library](https://support.google.com/googleplay/answer/7007852) excludes in-app purchases, and Play Console has no sharing setting. Sharing is through **AMK invite codes** |
| Seats | Purchaser + 5, counted on the gateway (Apple's own limit is 5 family members) | Purchaser + 5, counted on the gateway |
| Group level | Level 1 (above the individual plan, so moving between them is an upgrade or downgrade in the same group, and Apple prorates it) | Separate subscription; switching uses Play's replacement mode |

**Per-member quota, no shared pool (owner decision D4, 25 November 2026):** each member gets the
full **1,500 phrases / 60,000 characters a month**, the same as an individual AMK Plus subscriber.
It is counted per member, so one heavy user can't use up the rest of the family's translations.
Only successful Owl phrase translations count: failures, retries and restores don't, and offline or
on-device use is never counted. Family and individual Plus draw on the same paid capacity pool
(`AMK_PLUS_POOL_CHARS`).

### Price: €5.99 a month (owner decision, 25 November 2026)

Net is price ÷ (1 + VAT) × 0.85, the same calculation as the €2.14 individual figure. Proposed
promotion: **€3.99 for the first month** (introductory offer, plus win-back, promotional and code
offers at the same price).

| Storefront | VAT | €5.99 excl. VAT | **Net per family at €5.99** | €3.99 excl. VAT | **Net per family at €3.99 (promo month)** |
|---|---|---|---|---|---|
| Germany | 19 % | 5.03 | **4.28** | 3.35 | **2.85** |
| France | 20 % | 4.99 | **4.24** | 3.33 | **2.83** |
| Spain | 21 % | 4.95 | **4.21** | 3.30 | **2.80** |
| Italy | 22 % | 4.91 | **4.17** | 3.27 | **2.78** |
| Portugal | 23 % | 4.87 | **4.14** | 3.24 | **2.76** |
| Hungary | 27 % | 4.72 | **4.01** | 3.14 | **2.67** |

Cost per family (Google NMT $20 per 1M characters, €1 ≈ $1.15; 60,000 characters ≈ €1.04 per
member at the cap):

| Family | Cost | Margin at €5.99 (DE) | Margin at €3.99 promo (DE) |
|---|---|---|---|
| Typical: 3 active members, 27k characters each | €1.41 | **€2.87** | **€1.44** |
| Six typical users (27k characters each) | €2.82 | **€1.46** | **€0.03** |
| Four members at the 1,500-phrase cap | €4.17 | **€0.11** | −€1.32 |
| Worst case: purchaser + 5 members, all at the cap | €6.26 | **−€1.98** | −€3.41 |

**Cost note on D4:** with the full 1,500 phrases per member, a family breaks even at about four
members using their whole allowance. Six heavy users lose about €2 a month. Typical families
remain profitable. Watch `AMK_PLUS_POOL_CHARS` and the per-family usage. If heavy families become
common, the levers are: a family fair-use ceiling (e.g. 6,000 phrases per family), the price, or
EU-hosted cheaper translation (Project 3).

- €5.99 nets the same as two individual subscriptions (2 × €2.14 = €4.28), so the family plan
  never undercuts them. Two people already pay less than with two individual plans, and three or
  more much less.
- The promo month is positive for families of typical users and loses money when members use
  most of their allowance. Offer it to new subscribers (intro) and lapsed families
  (win-back), not as a public sale.
- Promotions follow section 2. €5.99 is the only public regular price. Offers are worded "€3.99
  for the first month, then €5.99/month". There are no strike-through prices unless €5.99 was the
  lowest price in the previous 30 days (Omnibus / PAngV §11). Log every campaign in section 9.
- Alternatives that were considered: €4.99 (net €3.56, worst-case margin €0.43, and a €3.99 promo
  would lose money) and €6.99 (net €4.99, but a hard sell against two individual plans at €5.98).

### How it works

- **Apple organiser.** The purchase is recorded like the individual plan (`appAccountToken` must
  match). Their uid owns family `ios-<env>-<originalTransactionId>`.
- **Apple family members.** Each member's device holds its own transaction with
  `inAppOwnershipType = FAMILY_SHARED`. The app sends it at `/session`. The gateway gives the member
  a seat (at most 5) and a member record `ios-<env>-shared-<originalTransactionId>-<uid>`. Apple
  doesn't document whether members' transaction ids equal the organiser's, so member records never
  overwrite the organiser's record.
- **Apple revocation.** A REVOKE for a FAMILY_SHARED transaction ends access for the family's Apple
  members. A member who is still shared gets it back the next time they open AMK, which sends a
  fresh transaction. A REFUND or REVOKE of the organiser's purchase ends access for everyone in the
  family. Apple members are removed in the organiser's Apple Family settings, not in AMK.
- **Android (and cross-platform) invites.** The purchaser taps "Invite" and gets a code like
  `AMK-7KQ2-…`, shared any way they like. Invites are single use, expire after 72 hours, and each
  open invite holds a seat. The purchaser can create at most 10 a day and can cancel all open
  invites. Redeeming a code is limited to 5 a minute per address. Unknown, used, expired and
  cancelled codes all return the same answer. Anyone with an AMK session can redeem, on Android or
  iOS. Joining a second family leaves the first.
- **Removal.** The purchaser removes an invited member by the anonymous id in the member list
  (never the uid), or a member leaves. Access ends at the member's next token, within an hour. That
  also applies to the keyboard's refresh path, which re-checks the family on every refresh. A
  refund, revoke or expiry of the family purchase (ASSN v2, RTDN) ends access for all members the
  same way.
- **Gateway routes** (session token required): `POST /family/status`, `/family/invite`,
  `/family/join {code}`, `/family/leave`, `/family/remove {member}`, `/family/invites/cancel`.
  Tokens carry the tier `family`.

### App screens (designed, not built: no Mac or JDK here)

- **Paywall:** two cards, "AMK Plus €2.99/month" and "AMK Plus Family €5.99/month · you + 5
  people". The family card says "Family members each get their own 1,500 cloud translations a
  month." On iOS add Apple's line: "Shared with your family through Apple Family Sharing".
- **Family screen** (purchaser): seats used, member list (anonymous ids, "Apple Family" or
  "Invited", joined date), an Invite button (shows the code, a Share button and the expiry),
  "Cancel open invites", and "Remove" for invited members. For Apple members it shows "Manage in
  Settings → Apple Account → Family Sharing".
- **Join:** "Have a family invite code?" in the AMK Plus screen, plus Leave family for members.

### Owner steps (click by click)

App Store Connect, Apps → AMK → Monetization → Subscriptions → group **AMK Plus**:
1. **Create** → Reference name `AMK Plus Family Monthly`, Product ID `amk_plus_family_monthly` → **Create**.
2. Duration 1 month. **Subscription Prices → Add** → home storefront → **€5.99** → confirm the equalised prices.
3. **Family Sharing → Turn On** → confirm the dialog (it warns that this can't be undone). Check again that this is the family product, not `amk_plus_monthly`.
4. Localisations: display name "AMK Plus Family" and description "Cloud phrase translation for you and up to 5 family members, each with their own monthly allowance. Offline dictionaries stay free." in en, es, de, fr, it, hu, pt.
5. In the group's **Subscription Levels**, drag `amk_plus_family_monthly` above `amk_plus_monthly`.
6. Intro, promotional, offer-code and win-back offers as in section 6 A6–A9, at **€3.99** for one month (IDs `family_promo_399`, `family_code_399`, `family_winback_399`).
7. Review screenshot of the paywall's family card. Submit with the app version that adds the family screens.

Play Console, AMK → Monetize with Play → Products → Subscriptions:
1. **Create subscription** → Product ID `amk_plus_family`, name "AMK Plus Family" → benefits and description as above.
2. **Add base plan** `monthly` → Auto-renewing, monthly, grace 7 days, hold 30 days → set the price **€5.99** (EUR) for all countries → **Activate**.
3. Offers mirroring section 6 B4 at **€3.99** for one billing period: `family-intro-399` (new customer acquisition), `family-winback-399` and `family-promo-399` (developer determined).
4. RTDN already covers all subscriptions; nothing new to set up.

Gateway: nothing new to configure. The family routes are on whenever sessions are configured.
