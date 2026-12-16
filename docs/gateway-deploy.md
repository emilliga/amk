# Gateway deploy for closed testing (cloud on, AMK Plus for testers)

Owner decision, 25 Nov 2026: the next builds (iOS 1.0.2 (50), Android rc39 (44)) go to closed
testing with cloud translation on, and every tester gets AMK Plus. The live Cloud Run service
`amk-owl-beta` (`https://amk-owl-beta-356122606661.europe-west1.run.app`) still runs the old
revision: `POST /session` returns 404. The builds keep that host, so the service is updated
in place.

Script: [`scripts/deploy-gateway.ps1`](../scripts/deploy-gateway.ps1). It only reads and prints the
plan unless you pass `-Apply`. Nothing here creates store products or changes store settings.

## Minimal set for `/session`

| What | Value | Done by |
|---|---|---|
| APIs | Run, Cloud Build, Artifact Registry, Secret Manager, Firestore, Translation, Play Integrity, Android Publisher | script |
| Firestore database | `entitlements`, same location as `(default)` | script |
| `AMK_SESSION_KEYS` / `AMK_SESSION_KID` | new secret `amk-session-keys` (EU replication), `{"1": <32 random bytes>}`, kid `1` | script |
| `AMK_TRIAL_KEY` | **unchanged value** (iOS uids and trial codes derive from it); moved to secret `amk-trial-key` if it is still a plain variable | script |
| `AMK_ENTITLEMENTS_DATABASE` | `entitlements` | script |
| `AMK_PLAY_PACKAGE` | `com.emili.adaptivekeyboard` | script |
| `AMK_PLAY_CERT_DIGESTS` | from `-PlayCertSha256` (Play app-signing certificate SHA-256, hex), converted to base64url | owner copies it from Play Console, script converts |
| `AMK_TRIAL_ALLOW_SANDBOX` | `true`, so TestFlight AppTransactions and sandbox purchases verify | script |
| `AMK_TESTER_PLUS_UNTIL` | `2027-01-31T23:59:59Z` | script |
| `AMK_TRANSLATION_REGION` | `eu` (D2), after a synthetic "hola amigo" check against `translate-eu.googleapis.com`; the script stops if it fails (`-TranslationRegion global` falls back) | script |
| Runtime account | Secret Accessor on both secrets, Cloud Datastore User | script |
| Max instances | 1 (the per-minute limits are in memory) | script |

Kept as they are: `AMK_TESTER_CODES`, quotas (`AMK_MONTHLY_BUDGET_CHARS` 400,000 and
`AMK_DAILY_BUDGET_CHARS` 15,000 by default), revocations, the kill switch.

## Run it

```powershell
winget install Google.CloudSDK
```

Open a new terminal, then sign in yourself:

```powershell
gcloud auth login
```

Dry run (reads only, prints every change):

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256 from Play Console>'
```

After the planner and owner confirm the printed list:

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256 from Play Console>' -Apply
```

The script prints the rollback command (traffic back to the current revision) before it
changes anything. After the deploy it checks: `/session/challenge` 200, `/session` with a
malformed proof 400 (404 today), `/session/refresh` 401, `/translate` without a token 401.

## Owner console steps (only the owner can do these)

**Play Console**
1. *Test and release → App integrity → Play Integrity API*: check that the linked Google Cloud
   project is **356122606661** (the gateway's project, and `AMK_CLOUD_PROJECT_NUMBER` in the
   Android build). If another project is linked, link 356122606661, or tell the planner the
   right number: Integrity decoding fails otherwise and Android stays on on-device translation.
2. *App integrity → App signing*: copy the **App signing key certificate SHA-256** for
   `-PlayCertSha256`. Add the upload certificate as a second value only if testers install
   builds signed with it.
3. *Users and permissions → Invite new users*: the gateway's runtime service account (the
   script prints it) with app access to AMK and **View app information** and **Manage orders
   and subscriptions**, so `/session` can read and acknowledge licence-tester purchases.
   Tester Plus itself does not need it.

**App Store Connect** (only if they don't exist yet)
4. Subscription group *AMK Plus* with `amk_plus_monthly` (€2.99) and `amk_plus_family_monthly`
   (€5.99, Family Sharing on), per `docs/monetization-plan.md` §6A and §10. TestFlight testers
   don't need them for tester Plus, only to try the purchase screens.

## What can wait until launch

- Webhook services `amk-entitlements-apple` and `amk-entitlements-play` (ASSN v2, RTDN, Pub/Sub).
  Without them a purchase is read when the app opens a session, so renewals and refunds show
  up at the next session instead of at once.
- Cloud Armor and the load balancer in front of the Apple webhook.
- Apple promotional offers (`AMK_APPLE_IAP_KEY*`, `AMK_APPLE_PROMO_OFFER`) and `AMK_PROMO_CAMPAIGN`.
- `AMK_LEGACY_CODES_UNTIL` (ending permanent trial codes).
- Raising budgets, the Google daily project quota and `AMK_RATES` together.

## AMK Plus for every user

Owner decision, 25 Nov 2026. To turn it on, redeploy with the same certificate digest as before.
The script keeps every other setting:

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256>' -PlusForAllUntil '2027-01-31T23:59:59Z' -Apply
```

It ends by itself on that date. To end it sooner, deploy with `AMK_PLUS_FOR_ALL_UNTIL` set in
the past. Budget notes are in `docs/monetization-plan.md` §8.

## Founder Plus: AMK Plus for good for the first 92 users

> **Cancelled (owner, 28 Nov 2026): do not deploy.** The code stays, and is off while `AMK_FOUNDER_PLUS_LIMIT` is unset.

Owner decision, 26 Nov 2026: "make amk plus free for the first 92 users". With
`AMK_FOUNDER_PLUS_LIMIT=92`, the first 92 users who open a session without a purchase keep
AMK Plus permanently. Plus-for-all stays off, because the command leaves `-PlusForAllUntil`
out. The tester switch stays as deployed.

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256>' -FounderPlusLimit 92 -Apply
```

- **Who gets a slot:** App Store downloads and Play-attested Android installs, on `/session`
  or `/session/refresh`. TestFlight and App Review downloads (Sandbox) never take one. A buyer
  takes none while their purchase is active. A founder who buys keeps the purchase tier, and
  founder Plus comes back if it lapses.
- **Storage:** slot `n` is written to `amk-users/{uid}` (`founder`, `founderAt`), and the count to
  `amk-founders/counter` (`count`), in the `entitlements` database. Both change in one commit
  with update-time preconditions, so the last slot can't be taken twice. No index or security
  rule change is needed: these are single-document reads and writes by the server's service
  account, and clients never reach Firestore.
- **Changing the number:** redeploy with another `-FounderPlusLimit`. Lowering it doesn't take
  Plus from anyone who already has a slot. `0` stops new grants.
- **Reinstalls:** on iOS the uid follows the App Store download (AppTransaction), so a reinstall
  keeps the same slot. On Android a reinstall or *Clear storage* creates a new random install
  id, so it is a new user and can take a second slot. Play Integrity gives no stable device or
  account id. The 7-day rebind only applies to purchases. See the report for options.

How many slots are used, either from the counter or from the gateway's log line at each grant:

```powershell
$p = gcloud projects describe 356122606661 --format='value(projectId)'
Invoke-RestMethod -Headers @{ Authorization = "Bearer $(gcloud auth print-access-token)"; 'x-goog-user-project' = $p } -Uri "https://firestore.googleapis.com/v1/projects/$p/databases/entitlements/documents/amk-founders/counter" | ForEach-Object { $_.fields.count.integerValue }
```

```powershell
gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="amk-owl-beta" AND jsonPayload.message="founder-plus slot"' --project $p --limit 100 --format='value(timestamp,jsonPayload.slot,jsonPayload.limit)'
```

## Public launch: end the tester switch (ready step)

Owner, 28 Nov 2026: "Remove the tester switch. Once we go public, we are still on the close
test period." Not yet. At the public launch (Play production, or App Store 1.0.2), end it so
every user is held to the free 30 phrases a month, and AMK Plus appears at that limit:

```powershell
$p = gcloud projects describe 356122606661 --format='value(projectId)'
gcloud run services update amk-owl-beta --region europe-west1 --project $p --remove-env-vars AMK_TESTER_PLUS_UNTIL
```

This makes a new revision with the same image and settings, without a rebuild. Every
Play-installed copy passes Integrity, so in production the switch would give everyone Plus
until its date (31 Jan 2027 as deployed). Tester sessions drop to Free within an hour (the
token lifetime). The next full deploy must pass `-TesterPlusUntil ''`, or the script adds the
switch back:

```powershell
./scripts/deploy-gateway.ps1 -PlayCertSha256 '<app signing SHA-256>' -TesterPlusUntil '' -Apply
```

AMK Plus visibility doesn't depend on this switch: the apps show AMK Plus once 30 phrases are
used this month, whatever the tier (owner, 28 Nov 2026). While `AMK_PLUS_FOR_ALL_UNTIL` is set,
ending the tester switch changes nothing for anyone until that date. See
`docs/plus-at-limit-test.md`, which has the plus-for-all deploy command.

## Not verified here

- The script has not run: gcloud is not installed on this laptop and the owner signs in.
  It parses in Windows PowerShell 5.1; the digest conversion matches Node's base64url.
- Removing a plain `AMK_TRIAL_KEY` and adding the secret reference in one `gcloud run deploy`
  is expected to work but untested; the script only does it if the key is still a plain
  variable, and the dry run shows whether it is.
- With 15,000 characters a day shared by everyone, testers can hit the daily limit (the app
  shows the temporary limit). Raise `AMK_DAILY_BUDGET_CHARS` and the Google daily quota
  together if that happens.
