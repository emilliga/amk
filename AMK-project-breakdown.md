# AMK — Project breakdown (22 Nov 2026)

Sources reviewed: the most complete local clone
(`Documents\Codex\2026-11-19\goal-prepare-amk-multilingual-smart-keyboard\work\amk`),
the newest sparse clone (`Documents\Codex\2026-11-21\launch-the-last-amk-ios-version\work\amk`,
gateway at Cloud Run revision `amk-owl-beta-00003-dac`), `docs/handover.md`, and `Documents\DAPS\AMK`.

## What AMK looks like today (relevant to all five projects)

| Area | Current state |
|---|---|
| Android | Java IME (`src/com/emili/adaptivekeyboard`), Play Alpha rc38. Phrase translation runs **on the device with ML Kit**, which is free and works offline once models download over Wi-Fi. |
| iOS | Swift keyboard extension + companion app, 1.0.1 (49) Ready for Review. Phrase translation goes through the **Google Cloud Translation gateway** and needs Full Access plus an opt-in. |
| Gateway | `services/phrase-translation` (Node on Cloud Run with 1 max instance, Firestore quota, Google NMT). Bearer tester codes plus HMAC trial codes tied to an Apple-signed download. Caps: 400k chars per month total, 10k per user per month, 15k per day. Kill switch. |
| Dictionaries | Built from **FreeDict `eng-XXX` TEI files**, where English is the headword. The schema is `translations(language, word, english, priority)`: **every entry pivots through English**. Vocabulary ranking comes from frequency lists (top 100k). Supported languages: en, es, de, fr, it, hu, pt; Turkish is in the gateway but not in the dictionary build. |
| CI/CD | Codemagic (iOS signing and TestFlight), GitHub Actions (currently blocked by a billing limit), language packs on GitHub Releases. |

**Why the dictionaries translate well from English but badly back into it:** the sources are English→X only. X→EN is the same table read backwards, and X↔Y runs X→EN→Y. Reversing loses sense ranking, because `priority` is ranked per English headword and not per foreign word. The pivot also mixes senses (the 19 Nov `mono` / `negro` / `macaco` harmful-sense incident is one symptom).

---

## Project 1 — Security audit & architecture

### Findings from this first pass (all need verification in the project)

1. **High: signing keys stored next to their passwords in plaintext.** `Documents\Codex\AMK-private-signing` holds `upload.jks` with `upload.pwd`, `ios-distribution.p12` / `.key.pem` with their `.pwd` files, and `AuthKey_6TD85JK67W.p8` (an App Store Connect API key). Copies of the `.p8`, cert and profiles also sit in `Documents\DAPS\AMK`. That folder is a git working copy whose `.gitignore` does **not** exclude `*.p8`; they are untracked today, but one `git add .` would commit them. About 12 copies of `build\alpha.keystore` are spread across Codex session folders. Any agent session or malware on this laptop can read all of them.
   → Move them into a password manager or encrypted vault and keep them only in Codemagic's encrypted variables. Delete the stray copies. Confirm Play App Signing is in use, so the upload key can be reset. Consider rotating the App Store Connect key.
2. **Medium: the gateway's rate limit is global and held in memory** (30 requests per minute for all users together, and 30 per minute for `/trial`). One valid trial code can starve every other user. Per-identity rate limits are needed before launch, plus Cloud Armor or API Gateway in front.
3. **Medium: trial codes are permanent bearer secrets** with no expiry or revocation. That is fine for a beta. For paid plans they must be replaced by entitlements checked on the server (see Project 2).
4. **Medium (to verify): Android may not honour `IME_FLAG_NO_PERSONALIZED_LEARNING`.** Password fields are handled (`TypingPolicy.password`), but I found no check for the incognito flag. If it is missing, personal vocabulary can learn from words typed in incognito browser tabs.
5. **Good, keep as is:** language packs are verified with SHA-256 hashes pinned in the app's bundled catalog, with host allow-listing. The gateway compares secrets in constant time, caps body sizes, never logs, and has a kill switch. Pack integrity is solid.
6. **To check:** whether the GitHub repo is public (handover links expose App Store Connect team and app IDs), 2FA and branch protection on GitHub, Codemagic and the Google Cloud console, Firestore security rules, the service account's least-privilege setup, budget alerts, dependency scanning (`pnpm-lock`, Gradle), and the iOS Full Access data flow.

**Target architecture:** secrets live only in a vault and CI. The gateway sits behind an API gateway with per-user tokens issued after store entitlement checks, per-user and per-IP rate limits, and WAF rules. Prompts and phrases are never logged. A DPIA is documented. Incident runbooks cover the kill switch and key rotation. Dependency and secret scanning run in CI.

---

## Project 2 — Revenue model (Android + iOS) and legal process

- **Product:** one auto-renewing monthly subscription, **"AMK Plus", €2.99**, the same SKU on both stores. Free users get offline dictionaries without limit plus **N cloud phrase translations per month** (the cap is enforced on the server and stored per entitlement ID).
- **€1.99 promotions:**
  - Apple: *introductory offers* (new subscribers), *promotional offers* (existing or lapsed subscribers, signed by your server), *offer codes*, *win-back offers*.
  - Google Play: *offers* on the base plan with developer-defined eligibility, plus promo codes.
- **Family plan (owner request, 25 Nov):** a second SKU, "AMK Plus Family", for up to 6 people. The price is the owner's decision; P2 proposes options (€4.99/month is a placeholder only).
  - Apple: a separate auto-renewable product with **Family Sharing** turned on in App Store Connect. That covers the organiser and up to 5 family members. Once Family Sharing is on for a product it cannot be turned off, so enable it only on the family SKU.
  - Google Play: P2 confirms against current Play docs whether subscriptions can be family-shared. If not, the purchaser invites members with invite codes, and each code links another AMK user ID to the same entitlement on the gateway.
  - Gateway: each member gets their own cloud quota (not a shared pool), so one heavy user can't use up the family's translations. Seats are counted on the server. Removing a member or a refund revokes that member's access through the store notifications.
  - Legal: the family terms in the ToS (who pays, seat limit, what happens when someone leaves). Apple's Family Sharing disclosure. Promotions for the family SKU follow the same Omnibus 30-day rule.
- **Engineering:** StoreKit 2 and Play Billing Library 7+. The gateway checks entitlements through the App Store Server API with Server Notifications v2, and through the Play Developer API with RTDN over Pub/Sub. One account-free "AMK user ID" links a purchase to the quota. Restore purchases, grace period, account hold, refund handling.
- **What you net per subscriber:** prices include VAT. With Germany's 19% VAT as an example, €2.99 → €2.51 before commission. After the 15% commission (Apple Small Business Program; Google charges 15% on all subscriptions) you keep **≈ €2.14**. At **€1.99** you keep **≈ €1.42**.
- **Legal checklist (have counsel confirm for your country):**
  - Apple Paid Apps Agreement, tax forms and bank details. Google Payments merchant profile.
  - **EU DSA trader status** declared on both stores (the public trader address and contact details are shown to users).
  - Business registration and income tax (the stores act as merchant of record for VAT).
  - Terms of Service and subscription terms, including auto-renewal disclosure, cancellation, and the 14-day withdrawal right with waiver wording for immediate digital content.
  - Updated privacy policy, App Privacy labels and the Play Data Safety form.
  - **The EU Omnibus price-reduction rule (PAngV §11 in Germany):** when you advertise a discount, the reference price must be the lowest price of the previous 30 days. *Frequent* €1.99 promotions can make "€2.99 → €1.99" claims misleading, so space promotions out or use offer types that are not advertised as a reduction.
  - Google Cloud Translation attribution (already done).
  - EU AI Act transparency check if LLM translation is added.

---

## Project 3 — DeepSeek as the built-in AI translation engine (study)

**Recommendation: do not use DeepSeek's hosted API for AMK; evaluate DeepSeek's open-weight models hosted in the EU instead.**

- **Legal blocker:** DeepSeek's API processes data in the PRC, and there is no EU adequacy decision for China. Berlin's data protection authority found DeepSeek's transfers unlawful under Art. 46 GDPR and asked Apple and Google to remove the app (June 2025). Italy's Garante acted too. A keyboard sends what users type, which is the most sensitive data category you handle. Store reviewers and users will treat "keystrokes sent to China" as a red flag.
- **Viable path:** the same open-weight models (V4 / V4.1-Flash) run by an EU-hosted provider or on your own EU GPUs. Expect roughly 3–10× DeepSeek's own API prices, still cheap per call, but with weaker latency guarantees than Google NMT.
- **Quality:** an LLM can return **ranked senses with part of speech, examples and register**, which plain NMT cannot. That is exactly what the dictionary ranking problem needs. The risks are hallucinated or offensive senses, which need the same suppression list as the dictionaries, and output that is not deterministic (use temperature 0 and a cache).
- **Latency:** NMT answers in ~100–200 ms; LLM first token takes ~0.5–2 s, worse at DeepSeek's peak hours. That is too slow for blocking word chips, but fine for asynchronous enrichment.
- **The study should produce:** a benchmark of about 500 phrases and 1,000 ambiguous words per language pair (Google NMT vs Google Translation LLM vs EU-hosted DeepSeek vs on-device ML Kit / Apple), scored on accuracy, latency at p50/p95, cost and refusals, plus a legal memo.

---

## Project 4 — Dictionary overhaul (accuracy and ranking in every direction)

- Replace English-pivot-only data with **direct bilingual sources for each direction**: Wiktextract/Kaikki for each language edition (es/de/fr/it/hu/pt Wiktionaries have their own translation tables), FreeDict X→EN where it exists, and OPUS/OpenSubtitles word alignments for usage frequency.
- Change the schema from `(language, word, english)` to **`(src_lang, src_word, tgt_lang, tgt_word, sense_id, pos, rank, source, confidence)`** so X→Y no longer needs English.
- **Ranking:** per source word, rank senses by corpus co-occurrence (alignment counts) × target-word frequency, plus a reviewed override table. Keep the harmful-sense suppression list and apply it in every direction.
- **Verification:** a round-trip consistency report (X→EN→X), a top-5,000 word gold set per language reviewed by native speakers (the `export-vocabulary-review.py` / `review-workbook.mjs` tools already exist), and CI gates on regressions.
- Add Turkish to the dictionary build, or remove it from the gateway languages.

---

## Project 5 — Experiment: offline basics + live cloud lookup as you type

### Design (both arms: Google and DeepSeek)

1. An **offline "everyday" pack** of about 3–5k lemmas plus inflections per language, built from Project 4's ranked data.
2. **On word boundary** (space or punctuation): look the word up offline first, so the chip appears instantly. Only on an **offline miss** call the cloud, batched and debounced at about 300 ms, through a **server-side word cache** (word translations repeat heavily under Zipf's law, so a shared cache removes most calls).
3. **Phrase translation** stays on demand. Use the on-device engine first (Android ML Kit; iOS Apple Translation where the extension allows it) and the cloud only when the user asks for higher quality or the device can't do it.
4. **Hard rules:** never send from password, incognito, `NO_PERSONALIZED_LEARNING` or email/URL fields. Live lookup is a separate explicit opt-in. Show a "Translated by Google/DeepSeek" badge.
5. **Metrics:** offline hit rate, cloud calls per active user, p95 latency, chip acceptance rate, cost per DAU, retention of free vs paid users.

### My take on the experiment

- **This is the right direction only if it is offline-first with a shared cache.** If every typed word goes to the cloud, cost runs at ~€2.50+ per user per month (more than you net from a subscriber), and you are effectively streaming a keylog to a server, which creates review and GDPR risk.
- **Single words are where NMT is weakest** (no context, no sense ranking). Live word lookup gives most value when the engine returns **ranked senses**. That favours an LLM arm, or simply your own improved dictionaries.
- **The biggest cost lever is not the engine choice. It is keeping phrases on the device** for free users. Android already does this with ML Kit.

### Cost estimate (assumptions stated, monthly)

Assumptions:
- A typical user types 600 words per day with live lookup on, which is 18k lookups per month.
- 90% of lookups hit the offline pack and 60% of the rest hit the server cache, leaving **720 billable word lookups**, about 5k characters.
- 15 phrases per day of 60 characters, about 27k characters per month.
- Free users: 30 cloud phrases plus 300 billable words, about 4k characters.
- Prices: Google NMT **$20 per 1M characters** with the first 500k characters per month free, applied as a $10 credit. DeepSeek V4.1-Flash **$0.15 in / $0.60 out per 1M tokens** off-peak and double at peak (third-party listings from Nov 2026; confirm on DeepSeek's own page). Infrastructure (Cloud Run, Firestore or Redis cache) is about $15–60 per month at these scales. €1 ≈ $1.15.

| Per user per month | Google NMT | DeepSeek API (CN) | DeepSeek open weights in the EU (est.) |
|---|---|---|---|
| Paid, offline-first and cached | **$0.64** (phrases $0.54 of it) | $0.02–0.04 | $0.06–0.20 |
| Paid, no offline pack and no cache | $3.06 | ~$0.15 | ~$0.50–1.50 |
| Free user at cap | $0.08 | $0.004 | ~$0.01–0.04 |

| 10,000 MAU, 5% convert (500 paying) | Google NMT | Google + on-device phrases for free users | DeepSeek API (CN) |
|---|---|---|---|
| Translation cost | ~$1,070 | ~$510 | ~$50 |
| + infrastructure | ~$60 | ~$60 | ~$60 |
| **Total cost** | **~$1,130 (~€980)** | **~$570 (~€500)** | **~$110 (~€95)** |
| Net revenue at €2.99 (€2.14 each) | €1,070 | €1,070 | €1,070 |
| Net revenue if everyone is on €1.99 promo (€1.42) | €710 → **loss** | €710 → small profit | €710 |

**Conclusion:** Google NMT is viable at €2.99 only if free users mostly run on the device (ML Kit / Apple) and the cloud is a paid feature. A tight free cap matters more than the engine choice. DeepSeek is about 10–20× cheaper per call, but its hosted API is a GDPR non-starter. EU-hosted open weights keep most of that saving if the latency is acceptable for asynchronous enrichment.

Sources: [Google Cloud Translation pricing](https://cloud.google.com/translation/pricing) · [DeepSeek pricing summary, Nov 2026 (third-party)](https://www.nxcode.io/resources/news/deepseek-api-pricing-complete-guide-2026) · [Berlin DPA press release on DeepSeek](https://www.datenschutz-berlin.de/fileadmin/user_upload/pdf/pressemitteilungen/2025/20250627-BlnBDI-Press-Release_DeepSeek.pdf) · [TechCrunch: Germany asks Apple/Google to remove DeepSeek](https://techcrunch.com/2025/06/27/germany-tells-apple-google-to-remove-deepseek-from-the-countrys-app-stores) · [IAPP analysis](https://iapp.org/news/a/deepseek-and-the-china-data-question-direct-collection-open-source-and-the-limits-of-extraterritorial-enforcement)

---

## Project 6 — Keyboard upgrades backlog

Collects keyboard and usability upgrades that don't belong to P1–P5. The items, scores and code pointers are in [P6-keyboard-upgrades-backlog.md](P6-keyboard-upgrades-backlog.md). Nothing is scheduled yet, and there is no P6 session yet: one is started when a batch is approved, and it moves the items into the iOS and Android release notepads.

Open (23 Nov 2026):
1. Tapping the word again hides meanings/etymology (1/5).
2. Typo suggestions (`ths` → the) and missing-space splitting (`theexample` → the example) (4/5; depends on P4).
3. Language detection while typing, with suggestions in that language first (4/5; depends on P4).
4. Number pad button next to ABC, shown only after tapping `123`, with a shorter space bar (2/5).

---

## Order and dependencies

1. **Security (P1)** first: rotating keys and adding per-user gateway limits come before taking money.
2. **Dictionaries (P4)** and the **DeepSeek study (P3)** in parallel. P3 is research only.
3. **Revenue (P2)** after P1's entitlement design. It reuses the gateway.
4. **Experiment (P5)** last. It needs P4's everyday pack and P3's decision for the DeepSeek arm; the Google arm can start earlier.
