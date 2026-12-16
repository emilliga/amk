# Egress decision memo: what may leave the device (25 November 2026)

For the owner's decisions **D1** (what may leave), **D2** (providers and jurisdictions) and **D3**
(offline build). It inventories every path by which typed text, or data derived from it, can leave
the device, on three branches:

| Label | Branch | Commit read |
|---|---|---|
| main | `origin/main` (plus P1 incognito fix on `claude/security-audit-482078`) | `968cc81` |
| P2 | `claude/subscriptions-ed1008` (AMK Plus, Android cloud NMT) | `c731554` |
| P5 | `claude/live-lookup-experiment-7ac333` (per-word live lookup) | `80e319c` |

Line references are `file:line` at those commits. "Typed text" means anything the user wrote.
"Derived data" means dictionary words or notes chosen from typed text, identifiers, and counts.
Language-pack downloads (`LanguagePacks.java`, `PackDownload.java`, `LanguagePacks.swift`) send no
typed or derived data and are left out of this inventory.

## 1. Inventory

### E1. iOS Owl phrase translation (main)

| | |
|---|---|
| Trigger | The user selects a phrase and taps a target language (`ios/Keyboard/KeyboardViewController.swift:1370-1377`; request at `:1377`) |
| Opt-in | Three gates, all off by default: a gateway host compiled into the build, Full Access, and the **Allow online translation** switch (`KeyboardViewController.swift:1350-1366`; `ios/Shared/AMKPreferences.swift:82-84` defaults to `false`; switch in `ios/Shared/KeyboardSettingsController.swift:59-64`) |
| Field exclusions | Secure-entry and phone-pad fields get the system keyboard (an iOS rule). **AMK adds no `keyboardType` or `textContentType` check** on this path |
| Sent | The selected phrase (≤ 1,000 code points), source, target, and the bearer code to the AMK gateway (`ios/Shared/KeyboardTranslation.swift:54-67`, ephemeral session, no redirects). The gateway forwards the phrase to Google Cloud Translation NMT (`services/phrase-translation/server.mjs`, `googleTranslator`) |
| Stored | Device: the trial code in App Group `UserDefaults` (`AMKPreferences.swift:78-80`). Gateway: pseudonymous per-identity character counters in Firestore. No phrase or translation is stored or logged |

### E2. iOS dictionary-note fallback (main)

| | |
|---|---|
| Trigger | A word's detail panel needs an English dictionary note in the phone language, and no local translation exists (`ios/Shared/DictionaryLocalization.swift:100-117`) |
| Opt-in | Same gates as E1, re-checked before every chunk (`DictionaryLocalization.swift:158-170`) |
| Field exclusions | None beyond E1. The text sent is dictionary text, not typed text, but it reveals which word the user inspected |
| Sent | English dictionary-source notes in chunks of ≤ 1,000 code points, `source=en`, the phone language, and the code, to the gateway and then Google |
| Stored | Device: translated notes cached in App Group / standard `UserDefaults`, keyed by SHA-256 of language and note (`DictionaryLocalization.swift:16-40`). Gateway: counters only |

### E3. Kaikki.org word notes (main, both platforms)

| | Android | iOS |
|---|---|---|
| Trigger | The user opens a word's meanings and local definitions, synonyms or origins are missing (`src/com/emili/adaptivekeyboard/AdaptiveIme.java:826-837`) | Same, in the detail panel (`ios/Keyboard/KeyboardViewController.swift:539-541`) |
| Opt-in | **None.** Runs whenever the device is online (`OnlineWordNotes.java:33-34`) | Full Access only; **not** behind Allow online translation |
| Field exclusions | Password fields have no suggestions, so no word chips. **Incognito fields are excluded on P1** (`AdaptiveIme.java:160,832`); main has no incognito check | None |
| Sent | The word and its dictionary language in the URL path to `https://kaikki.org/dictionary/<Language>/meaning/…/<word>.jsonl` (`OnlineWordNotes.java:25`; `OnlineWordNotes.swift:18`), the device IP, and the User-Agent `AMK/1.0 (…)` (`OnlineWordNotes.java:36`; `OnlineWordNotes.swift:41`) |
| Stored | Device: in-memory cache of 64 entries. iOS uses `URLSession.shared`, so responses can also land in the on-disk URL cache (audit F9). Kaikki.org is an independent third party: its server logs are outside AMK's control |

### E4. P2 Android cloud phrase translation (AMK Plus)

| | |
|---|---|
| Trigger | The user taps a phrase target and on-device ML Kit fails, or the user long-presses the target to ask for cloud quality (`AdaptiveIme.java:670`, `:676-677` on P2) |
| Opt-in | **Allow cloud translation** switch, off by default (`CloudTranslation.java:39-40`; `PlusActivity.java:24-27`), plus a gateway host compiled into the build |
| Field exclusions | `TypingPolicy.cloudAllowed` (`TypingPolicy.java:17-20` on P2): text fields with suggestions only; excludes password, incognito (`IME_FLAG_NO_PERSONALIZED_LEARNING`), URI (16), email (32) and web-email (208) variations. Evaluated per session at `AdaptiveIme.java:162` |
| Sent | The phrase (≤ 1,000 code points), source and target, with a 1 h session token, to the gateway `/translate`, then Google NMT. `/session` sends the Play Integrity token, a random install id, the server challenge and an optional Play purchase token |
| Stored | Device: access token, refresh credential, install id and purchase token in app-private preferences (`cloud_translation`; backups disabled). Gateway: pseudonymous uid, tier, hashed purchase token, refresh-credential hash, counters (named `entitlements` database plus quota). No text stored or logged |

### E5. P5 per-word live lookup

| | Android | iOS |
|---|---|---|
| Trigger | **No tap.** Every offline dictionary miss at a word boundary is queued, debounced and batched (`AdaptiveIme.java:41` on P5; `LiveLookup.java:89-103`) | Same, while the strip shows word chips (`KeyboardViewController.swift:1071-1073` on P5) |
| Opt-in | Separate **live lookup** opt-in, off by default, plus an experiment build flag, a gateway host and a manually entered tester code (`LiveLookup.java:64-66`) | `allowsLiveLookup`, off by default (`AMKPreferences.swift:86-95` on P5), plus Full Access |
| Field exclusions | `TypingPolicy.cloudAllowed` (`TypingPolicy.java:19-23` on P5; same rules as E4), set at `AdaptiveIme.java:163`. `LiveLookupPolicy.wordAllowed` sends only 1–32-letter words with no digits, and drops capitalised mid-sentence words (likely names) (`LiveLookupPolicy.java:17-24`) | `LiveLookupPolicy.fieldAllowed(secure:keyboardType:contentType:)` (`KeyboardViewController.swift:73-76` on P5), plus the same word rule |
| Sent | Batches of single words, source, target list and engine (`google` or `deepseek`) to the gateway `/lookup` (`LiveLookup.java:95`; `KeyboardTranslation.swift:85-92` on P5). The gateway sends cache misses to Google NMT or to a DeepSeek model at `AMK_DEEPSEEK_BASE_URL` (`engines.mjs:40-44`). Also: a daily counts-only `/stats` report (`LiveLookup.java:83-87`), and an Android phrase `/translate` path (`LiveLookup.java:108-114`) |
| Stored | Gateway: a **shared word cache** in Firestore `amk-word-cache`, keyed by SHA-256 of engine, pair and word, holding the translation with a 30-day TTL (`word-cache.mjs:4-10,65-69`). Request log lines hold counts plus a **daily-rotating pseudonym** (`lookup.mjs:32,104-107`), no words. The cache key is a hash of a low-entropy word, so it can be reversed by dictionary attack: treat it as storing the word |

This is the only path that sends text **without a per-request user action**. It is a continuous
stream of the user's vocabulary, filtered by the offline-miss rule.

### Not covered by the G2 guardrail
- **ML Kit** (`LocalTranslation.java`) translates on the device, but Google's SDK downloads models
  and sends diagnostics (Firebase installations, configured languages; disclosed in
  `assets/privacy-policy.txt`). G2 cannot see network use inside libraries.
- **Apple Translation** (iOS) runs on the device with installed models.
- `/trial` (main) and `/session` (P2) send store-signed identifiers, not text.

## 2. Contradictions to fix whatever is decided

- `AndroidManifest.xml:4` requests `INTERNET` on main, and has done since about rc8.
  - `README.md:92` says "Android requests no internet permission".
  - `README.md:29-31` says Android uses the Internet "for dictionary files only" and that "typed text
    is never sent".

  Both statements are wrong on main: Kaikki receives the inspected words (E3). Replace both with one
  accurate paragraph once D1 is decided.
- The hosted privacy notice (`language-packs/privacy.html`) omits Kaikki (audit F8). The draft text
  is in [section 5](#5-draft-hosted-privacy-notice-text-f8-not-published).
- The in-app policy says online notes are "cached only in memory". This is not strictly true on iOS
  (E3, audit F9).

## 3. Decisions

### D1: what may leave the device

| Option | Meaning | Paths allowed |
|---|---|---|
| D1-a Offline only | Nothing derived from typing leaves | Packs only. Remove E1–E5 |
| D1-b Explicit request | Only text the user explicitly asks to translate or look up, one request per action | E1, E2, E3 (with fixes), E4 |
| D1-c Explicit + live | D1-b plus background per-word lookup for opted-in users | E1–E5 |

**Recommendation: D1-b now. Keep D1-c (E5) an internal experiment, not a public feature**, until:
- its metrics prove an offline-first hit rate high enough that only rare words leave;
- the DPIA (audit A6) is updated for continuous sending;
- store review is consulted.

E5 is the path that makes AMK look like a keylogger, and every word of value can come from P4's
improved offline packs instead. Required fixes for D1-b:
1. **E3 behind an opt-in on Android** (an "Online word notes" switch, default off), and behind
   Allow online translation **or** its own switch on iOS. Exclude password, incognito, URL and email
   fields on iOS too (reuse P5's `LiveLookupPolicy.fieldAllowed`).
2. **E1/E2 field check on iOS**: same `fieldAllowed` rule before any gateway request, not only for E5.
3. **One shared field policy per platform** (Android `TypingPolicy.cloudAllowed`, iOS
   `fieldAllowed`). P2 and P5 currently each add their own `cloudAllowed` to `TypingPolicy.java`
   with identical rules: merge them into one before either lands.
4. Every path shows the provider badge, which E1, E4 and E5 already do.

### D2: providers and jurisdictions

| Provider | Path | Jurisdiction | Status |
|---|---|---|---|
| Google Cloud Translation (NMT) | E1, E2, E4, E5-A | Cloud Run `europe-west1`. The Translation call uses the `global` location, so processing may leave the EU | Google Cloud DPA + SCCs. Covered |
| Kaikki.org | E3 | Hosted outside AMK's control; independent controller | No DPA possible. Disclosure only |
| DeepSeek model | E5-B | Wherever `AMK_DEEPSEEK_BASE_URL` points | **Undecided**. The DeepSeek-hosted API processes in the PRC (no adequacy; Berlin DPA action, June 2025) |
| Apple, Google stores | `/trial`, `/session` | US | Store terms. Identifiers only |

**Recommendation:**
- Keep Google NMT as the only text processor.
- Move the Translation call to an EU location (`europe-west4` or another supported EU region) if the
  model is offered there, and record the result.
- Allow a DeepSeek arm **only** with open weights hosted in the EU under a DPA. Never use
  `api.deepseek.com`.
- Enforce this in code: `engines.mjs` should reject any `AMK_DEEPSEEK_BASE_URL` host that is not on
  a reviewed allow-list.
- Keep Kaikki as a disclosed, opt-in convenience, or replace it by bundling the Wiktextract data in
  packs (P4). That removes E3 entirely and is the better long-term answer.

### D3: offline build

| Option | How | Pros | Cons |
|---|---|---|---|
| D3-a No-INTERNET flavour | A Gradle product flavour whose merged manifest drops `INTERNET` and `ACCESS_NETWORK_STATE` (`tools:node="remove"`), shipped as a separate "AMK Offline" listing or a sideload APK | Verifiable by anyone (`aapt dump permissions`); the strongest promise; a G1 variant can assert it | Packs must be bundled or side-loaded (size); no ML Kit model downloads; two builds to test and list |
| D3-b One build, call-site allow-list | Keep `INTERNET`; G2 plus the per-endpoint check below keep every egress path reviewed and opt-in | One build; packs and models download | The promise is policy, not platform-enforced; users must trust it |

**Recommendation: D3-b for the store build, now.** Correct the README and declare the network uses
honestly. Revisit D3-a only if privacy-focused users ask for it: it is cheap to add later as a
flavour with bundled packs. Either way, delete the "no internet permission" claim today.

## 4. Proposed per-endpoint guardrail (closes the G2 file-level gap)

G2 allow-lists **files**. P5's iOS live lookup adds a new purpose (`/lookup`) inside the already
allowed `KeyboardTranslation.swift`, and G2 cannot see it. Proposal (owner approval needed before the
allow-list is edited):

```python
# tests/guardrails_test.py: G2b. Every endpoint a client contacts is reviewed.
NETWORK_ENDPOINTS = {
    ('ios/Shared/KeyboardTranslation.swift', 'translate'): 'E1/E2 opt-in phrase and note translation',
    ('ios/Shared/KeyboardTranslation.swift', 'trial'): 'Apple-download trial code (no text)',
    ('ios/Shared/OnlineWordNotes.swift', 'kaikki.org'): 'E3 Kaikki word notes',
    ('src/com/emili/adaptivekeyboard/OnlineWordNotes.java', 'kaikki.org'): 'E3 Kaikki word notes',
    # language packs: github.com/emilliga/amk-language-packs (already covered by G4)
}
ENDPOINT = re.compile(
    r'"https://([a-z0-9.-]+)'                         # literal hosts
    r'|post\("/([a-z/]+)"'                            # Android gateway paths
    r'|appendingPathComponent\("([a-z/]+)"\)'         # iOS gateway paths
    r'|URL\(string: "https://" \+ host \+ "/([a-z/]+)"')
```

The test collects `(file, host-or-path)` pairs from every G2 file and fails on any pair that is not in
`NETWORK_ENDPOINTS`. On P2 this flags `CloudTranslation.java` paths `/session`, `/session/challenge`,
`/session/refresh` and `/translate`. On P5 it flags `KeyboardTranslation.swift: lookup` and
`LiveLookup.java: /lookup, /stats, /translate`. Each needs a D1 decision and a reason. A matching
gateway-side test can assert that `server.mjs` routes equal a reviewed set, so a new server route
also needs review.

## 5. Draft hosted privacy notice text (F8, not published)

For `language-packs/privacy.html` (served at `emilliga.github.io/amk-language-packs/privacy.html`)
and `docs/privacy-policy.html`, under the dictionary section. It assumes the D1-b fixes (opt-in on
both platforms, sensitive fields excluded). If the owner keeps today's behaviour, drop the bracketed
sentence and say Android needs no switch.

> **Online word notes (Kaikki.org).** When you open the meaning or origin of a word that your
> installed dictionary does not explain, AMK can request that single word from Kaikki.org, which
> publishes Wiktionary data (CC BY-SA 4.0). The request contains the word and its dictionary
> language in the web address, plus ordinary network information such as your IP address and AMK's
> app name. It never contains the surrounding text, your personal words, phrase translations or
> passwords. [Online word notes are off until you turn them on in AMK settings, and they never run in
> password, private-browsing, web-address or email fields.] AMK keeps the results only temporarily
> on your device. Kaikki.org is operated independently of AMK and handles requests under its own
> terms: https://kaikki.org/

## 6. Owner decisions and applied fixes (25 November 2026)

**D1:** only text the user explicitly asks to translate or look up may leave the device. P5's
per-word live lookup (E5) stays internal. **D2:** Google only, in an EU location if Google offers
one; DeepSeek only as a later local experiment; DeepSeek's hosted API is excluded. **D3:** option (b),
one app version that keeps `INTERNET`, with the call-site and per-endpoint guardrails; the README says
"works offline; uses the Internet only for downloads and features you turn on." **D4** (free-tier
counting) is decided and belongs to P2.

Applied on `claude/security-audit-482078`. Nothing is built, installed or deployed: builds are on
hold.

| Fix | Where | Verified here |
|---|---|---|
| Kaikki notes (E3) behind an explicit **Online word notes** opt-in, off by default | Android `Preferences.onlineWordNotes`, `SetupActivity` switch, gate in `AdaptiveIme.showMeanings` and `OnlineWordNotes.lookup`. iOS `AMKPreferences.allowsOnlineWordNotes`, `KeyboardSettingsController` switch, gate in `KeyboardViewController.showMeaningChoices` and `OnlineWordNotes.lookup` | Android compiles against android-36; iOS **not compiled** (no Mac) |
| Field check before any egress | Android `TypingPolicy.cloudAllowed` (same lines as P2) gates Kaikki. iOS `EgressPolicy.fieldAllowed` (same rule as P5's `LiveLookupPolicy.fieldAllowed`) gates Owl (E1), the dictionary-note fallback (E2) and Kaikki (E3) | `KeyboardFeaturesTest` 111 checks pass; iOS XCTest added, **not run** |
| Provider badges | E1, E2 and E4 already show the Google badge. Kaikki panels now show "Online notes from Kaikki.org (Wiktionary, CC BY-SA 4.0)" on both platforms | Visual check pending (device or simulator) |
| iOS Kaikki session (audit F9) | Ephemeral session, no redirects, no URL cache | Not compiled |
| Provider host allow-list (D2) | `services/phrase-translation/providers.mjs`: only `translate.googleapis.com` and `translate-eu.googleapis.com`; any `*.deepseek.com` / `*.deepseek.ai` host is refused even if listed. `googleTranslator` builds its URL through `providerEndpoint` | `providers.test.mjs`; all gateway tests 13/13 in 5 runs |
| README | "No internet permission" and "typed text is never sent" replaced by a Network use section | Re-read |
| Guardrail G2b | Per-endpoint and gateway-route allow-list | 5/5 here; fails on P2 and P5 by design |

**For P5 when it returns:** `engines.mjs` must build every provider URL with `providerEndpoint()`
from `providers.mjs`, including `AMK_DEEPSEEK_BASE_URL`. A local DeepSeek experiment then needs an
owner-approved host entry, and the hosted API stays refused by the hard exclusion. E5 must stay
behind its experiment flag (D1).

**For P2 and P5:** keep the single `TypingPolicy.cloudAllowed` when merging. This branch has P2's
exact lines, so the merge is a no-op on that method.

### EU location for Google Translation (D2)

Google's Cloud Translation documentation (*Global and multi-regional endpoints*, read 25 Nov 2026)
offers an EU multi-regional endpoint:
- **Host:** `translate-eu.googleapis.com`.
- **Location:** the request path must name a region inside the EU, and the example is `europe-west1`
  (`POST https://translate-eu.googleapis.com/v3/projects/PROJECT/locations/europe-west1:translateText`).
- **Residency:** with a multi-regional endpoint, data at rest and ML processing stay within the EU's
  continental boundaries. The page does not call this a guarantee.
- **Limits:**
  - Custom AutoML models are not supported, and only the pre-trained NMT model can be used.
  - Preview features are not supported.
  - Resources created through the global endpoint can't be reached through the EU one, and the reverse.
  - The page's model example is `models/general/base`, and it does not name `general/nmt`.

What is in the code: `AMK_TRANSLATION_REGION=eu` switches the gateway to that endpoint and location.
The default stays `global`, so the live gateway does not change until the owner flips it.

Before switching, the owner (or a session allowed to call the live project) must:
1. Send one synthetic `translateText` request to the EU endpoint with `models/general/nmt`, and with
   `general/base` if `nmt` is refused. Then set the model accordingly.
2. Check that the project's 15,000-character daily quota applies to the EU location as well. Quotas
   may be per location, and the backstop must still hold.
3. Confirm all 8 AMK languages translate in all 56 directions through the EU endpoint.
4. Redeploy with `AMK_TRANSLATION_REGION=eu`, then update the privacy notice and the DPIA
   (processing in the EU instead of "global").
