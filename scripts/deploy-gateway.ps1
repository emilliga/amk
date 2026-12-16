<#
.SYNOPSIS
  Updates the live AMK phrase gateway (Cloud Run service amk-owl-beta) in place so POST /session works for
  closed testing, with AMK Plus for every tester until -TesterPlusUntil. See docs/gateway-deploy.md.

.DESCRIPTION
  Without -Apply the script only READS (gcloud describe/list) and prints every command that would change
  something. With -Apply it runs them. Run it from the repository root after `gcloud auth login` (the owner
  signs in; the script never asks for or stores credentials).

  What it changes with -Apply, in order:
    1. Enables the APIs the gateway needs.
    2. Creates the Firestore database `entitlements` in the same location as (default), if missing.
    3. Creates the Secret Manager secret `amk-session-keys` with one new random 32-byte key (kid 1), if missing.
       Moves AMK_TRIAL_KEY into Secret Manager (same value, never printed) if it is still a plain variable.
    4. Grants the gateway's runtime service account access to those secrets and Cloud Datastore User.
    5. Builds services/phrase-translation and deploys it as a new revision of the same service (same host),
       adding the session, Play, sandbox, region and tester-Plus settings. Existing settings are kept.
    6. Checks the new routes respond (no secrets, no real text).

.EXAMPLE
  ./scripts/deploy-gateway.ps1 -PlayCertSha256 'AB:CD:...'          # dry run: read and print the plan
  ./scripts/deploy-gateway.ps1 -PlayCertSha256 'AB:CD:...' -Apply   # make the changes
#>
[CmdletBinding()]
param(
    [string]$ProjectNumber = '356122606661',
    [string]$Region = 'europe-west1',
    [string]$Service = 'amk-owl-beta',
    # Play Console > Test and release > App integrity > App signing key certificate > SHA-256 (hex, with or without colons).
    # Add the upload key certificate too if testers install builds signed with it (internal app sharing).
    [string[]]$PlayCertSha256 = @(),
    [string]$PlayPackage = 'com.emili.adaptivekeyboard',
    [string]$TesterPlusUntil = '2027-01-31T23:59:59Z',
    # Owner decision 25 Nov 2026: every user (App Store included) gets AMK Plus until this date. Empty leaves it unset.
    [string]$PlusForAllUntil = '',
    # Owner decision 26 Nov 2026: the first N users without a purchase keep AMK Plus for good. Empty leaves it as deployed; 0 turns it off.
    [string]$FounderPlusLimit = '',
    [ValidateSet('eu', 'global')][string]$TranslationRegion = 'eu',
    [switch]$SkipEuCheck,
    [switch]$Apply
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3

$repo = Split-Path -Parent $PSScriptRoot
$source = Join-Path $repo 'services/phrase-translation'
$planned = New-Object System.Collections.Generic.List[string]

if (-not (Get-Command gcloud -ErrorAction SilentlyContinue)) {
    throw 'gcloud is not installed. Install it with: winget install Google.CloudSDK  (then open a new terminal and run gcloud auth login)'
}

# Windows PowerShell 5.1 drops embedded double quotes when it passes arguments to native programs.
function ConvertTo-NativeArgument([string]$Value) {
    if ($PSVersionTable.PSVersion.Major -lt 7 -or ($PSVersionTable.PSVersion.Major -eq 7 -and $PSVersionTable.PSVersion.Minor -lt 3)) {
        return $Value -replace '"', '\"'
    }
    return $Value
}

# Read-only gcloud call; returns stdout text, or $null when the command fails (for example, not found).
function Read-Gcloud([string[]]$Arguments) {
    # Windows PowerShell 5.1 turns redirected stderr into an error record, which 'Stop' would make fatal.
    $ErrorActionPreference = 'Continue'
    $output = & gcloud @Arguments 2>$null
    if ($LASTEXITCODE -ne 0) { return $null }
    return ($output -join "`n")
}

# A changing gcloud call: printed in a dry run, run with -Apply.
function Invoke-Change([string]$Why, [string[]]$Arguments) {
    $shown = 'gcloud ' + (($Arguments | ForEach-Object { if ($_ -match '\s') { "'$_'" } else { $_ } }) -join ' ')
    $planned.Add("# $Why`n$shown")
    Write-Host ''
    Write-Host "# $Why" -ForegroundColor Cyan
    Write-Host $shown
    if ($Apply) {
        # Splat a variable: '& gcloud @(...)' reached gcloud.cmd as one argument in Windows PowerShell 5.1.
        [string[]]$native = @($Arguments | ForEach-Object { ConvertTo-NativeArgument $_ })
        & gcloud @native
        if ($LASTEXITCODE -ne 0) { throw "Failed: $Why" }
    }
}

# Adds a secret version from a value held only in memory and a temporary file that is deleted at once.
function Add-SecretVersion([string]$Secret, [string]$Value, [string]$Why) {
    $shown = "gcloud secrets versions add $Secret --project $projectId --data-file <temporary file, deleted afterwards>"
    $planned.Add("# $Why`n$shown")
    Write-Host ''
    Write-Host "# $Why" -ForegroundColor Cyan
    Write-Host $shown
    if (-not $Apply) { return }
    $file = [System.IO.Path]::GetTempFileName()
    try {
        [System.IO.File]::WriteAllText($file, $Value, (New-Object System.Text.UTF8Encoding($false)))
        & gcloud secrets versions add $Secret --project $projectId --data-file $file | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Failed: $Why" }
    } finally {
        Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
    }
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    return [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

# --- 0. Who and where (read-only) -------------------------------------------------------------------------
$account = Read-Gcloud @('auth', 'list', '--filter=status:ACTIVE', '--format=value(account)')
if (-not $account) { throw 'No signed-in gcloud account. Run: gcloud auth login' }
Write-Host "Signed in to gcloud (account not shown)." -ForegroundColor Green
$projectId = Read-Gcloud @('projects', 'describe', $ProjectNumber, '--format=value(projectId)')
if (-not $projectId) { throw "Cannot read project $ProjectNumber with this account." }
Write-Host "Project: $projectId ($ProjectNumber)"

$serviceJson = Read-Gcloud @('run', 'services', 'describe', $Service, '--region', $Region, '--project', $projectId, '--format=json')
if (-not $serviceJson) { throw "Cloud Run service $Service not found in $Region." }
$serviceInfo = $serviceJson | ConvertFrom-Json
$container = $serviceInfo.spec.template.spec.containers[0]
$runtimeAccount = $serviceInfo.spec.template.spec.serviceAccountName
if (-not $runtimeAccount) { $runtimeAccount = "$ProjectNumber-compute@developer.gserviceaccount.com" }
$serviceUrl = $serviceInfo.status.url
$previousRevision = $serviceInfo.status.latestReadyRevisionName
$rollback = "gcloud run services update-traffic $Service --region $Region --project $projectId --to-revisions $previousRevision=100"
Write-Host "Service: $Service, URL $serviceUrl, revision $previousRevision, runtime account $runtimeAccount"
Write-Host "Rollback if needed: $rollback"
$envEntries = @()
if ($container.PSObject.Properties.Name -contains 'env' -and $container.env) { $envEntries = @($container.env) }
Write-Host 'Current settings (names only):'
foreach ($entry in $envEntries) {
    $kind = if ($entry.PSObject.Properties.Name -contains 'valueFrom') { 'secret ' + $entry.valueFrom.secretKeyRef.name } else { 'plain' }
    Write-Host ("  {0} ({1})" -f $entry.name, $kind)
}
function Get-EnvEntry([string]$Name) { return $envEntries | Where-Object { $_.name -eq $Name } | Select-Object -First 1 }

# --- Inputs -----------------------------------------------------------------------------------------------
if (-not $PlayCertSha256.Count) {
    throw 'Pass -PlayCertSha256 with the Play app-signing certificate SHA-256 from Play Console (App integrity > App signing).'
}
$digests = New-Object System.Collections.Generic.List[string]
foreach ($hex in $PlayCertSha256) {
    $clean = ($hex -replace '[:\s]', '').ToLowerInvariant()
    if ($clean -notmatch '^[0-9a-f]{64}$') { throw "Not a SHA-256 hex digest: $hex" }
    $bytes = [byte[]](0..31 | ForEach-Object { [Convert]::ToByte($clean.Substring($_ * 2, 2), 16) })
    $encoded = ConvertTo-Base64Url $bytes
    # Play Integrity reports base64url; list both the unpadded and padded spellings so either matches.
    $digests.Add($encoded); $digests.Add($encoded + '=')
}
$digestJson = '[' + (($digests | ForEach-Object { '"' + $_ + '"' }) -join ',') + ']'
$until = $null
# -TesterPlusUntil '' removes the tester switch (public launch, docs/gateway-deploy.md).
if ($TesterPlusUntil) {
    $parsedUntil = [DateTimeOffset]::MinValue
    if (-not [DateTimeOffset]::TryParse($TesterPlusUntil, [ref]$parsedUntil)) { throw "Not an ISO 8601 date: $TesterPlusUntil" }
    if ($parsedUntil -gt [DateTimeOffset]::UtcNow.AddDays(366)) { throw 'The gateway refuses a tester Plus date more than a year ahead.' }
    $until = $parsedUntil
}
if ($FounderPlusLimit -and ($FounderPlusLimit -notmatch '^\d{1,6}$' -or [int]$FounderPlusLimit -gt 100000)) {
    throw 'FounderPlusLimit must be a whole number from 0 to 100000.'
}
$allUntil = $null
if ($PlusForAllUntil) {
    $parsed = [DateTimeOffset]::MinValue
    if (-not [DateTimeOffset]::TryParse($PlusForAllUntil, [ref]$parsed)) { throw "Not an ISO 8601 date: $PlusForAllUntil" }
    if ($parsed -gt [DateTimeOffset]::UtcNow.AddDays(366)) { throw 'The gateway refuses a Plus-for-all date more than a year ahead.' }
    $allUntil = $parsed
}

# --- 1. APIs ------------------------------------------------------------------------------------------------
$apis = 'run.googleapis.com', 'cloudbuild.googleapis.com', 'artifactregistry.googleapis.com', 'secretmanager.googleapis.com',
    'firestore.googleapis.com', 'translate.googleapis.com', 'playintegrity.googleapis.com', 'androidpublisher.googleapis.com'
$enabled = Read-Gcloud @('services', 'list', '--enabled', '--project', $projectId, '--format=value(config.name)')
$missing = @($apis | Where-Object { -not $enabled -or ($enabled -split "`n") -notcontains $_ })
if ($missing.Count) { Invoke-Change 'Enable the APIs the gateway uses' (@('services', 'enable') + $missing + @('--project', $projectId)) }
else { Write-Host 'APIs: all enabled.' }

# --- 2. Firestore database `entitlements` -----------------------------------------------------------------------
$defaultLocation = Read-Gcloud @('firestore', 'databases', 'describe', '--database=(default)', '--project', $projectId, '--format=value(locationId)')
if (-not $defaultLocation) { $defaultLocation = $Region }
if (Read-Gcloud @('firestore', 'databases', 'describe', '--database=entitlements', '--project', $projectId, '--format=value(name)')) {
    Write-Host 'Firestore database entitlements: exists.'
} else {
    Invoke-Change "Create the Firestore database entitlements in $defaultLocation (same as the quota database)" @(
        'firestore', 'databases', 'create', '--database=entitlements', "--location=$defaultLocation", '--type=firestore-native', '--project', $projectId)
}

# --- 3. Secrets --------------------------------------------------------------------------------------------------
$sessionKid = '1'
$sessionEnv = Get-EnvEntry 'AMK_SESSION_KID'
if (Read-Gcloud @('secrets', 'describe', 'amk-session-keys', '--project', $projectId, '--format=value(name)')) {
    if (-not $sessionEnv) { throw 'Secret amk-session-keys exists but the service has no AMK_SESSION_KID. Check it by hand before rerunning.' }
    $sessionKid = $sessionEnv.value
    Write-Host "Secret amk-session-keys: exists (active kid $sessionKid)."
} else {
    Invoke-Change 'Create the session key secret (stored in the EU only)' @(
        'secrets', 'create', 'amk-session-keys', '--replication-policy=user-managed', "--locations=$Region", '--project', $projectId)
    $key = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
    Add-SecretVersion 'amk-session-keys' ('{"1":"' + (ConvertTo-Base64Url $key) + '"}') 'Add a new random 32-byte session key as kid 1'
}

$trialEnv = Get-EnvEntry 'AMK_TRIAL_KEY'
$trialSecretRef = 'amk-trial-key:latest'
$removePlainTrialKey = $false
if (-not $trialEnv) {
    throw 'The service has no AMK_TRIAL_KEY. iOS uids derive from it, so do not invent a new one here: stop and check.'
} elseif ($trialEnv.PSObject.Properties.Name -contains 'valueFrom') {
    $trialSecretRef = $trialEnv.valueFrom.secretKeyRef.name + ':' + $trialEnv.valueFrom.secretKeyRef.key
    Write-Host "AMK_TRIAL_KEY: already a Secret Manager reference ($trialSecretRef)."
} else {
    # Same value (it must never change: trial codes and iOS uids derive from it), moved into Secret Manager.
    if (-not (Read-Gcloud @('secrets', 'describe', 'amk-trial-key', '--project', $projectId, '--format=value(name)'))) {
        Invoke-Change 'Create the trial key secret (stored in the EU only)' @(
            'secrets', 'create', 'amk-trial-key', '--replication-policy=user-managed', "--locations=$Region", '--project', $projectId)
    }
    Add-SecretVersion 'amk-trial-key' $trialEnv.value 'Copy the current AMK_TRIAL_KEY value into Secret Manager unchanged'
    $removePlainTrialKey = $true
}

# --- 4. Access for the runtime account ------------------------------------------------------------------------
foreach ($secret in @('amk-session-keys', ($trialSecretRef -split ':')[0])) {
    Invoke-Change "Let the gateway read $secret" @(
        'secrets', 'add-iam-policy-binding', $secret, "--member=serviceAccount:$runtimeAccount",
        '--role=roles/secretmanager.secretAccessor', '--project', $projectId)
}
$roles = Read-Gcloud @('projects', 'get-iam-policy', $projectId, '--flatten=bindings[].members',
    "--filter=bindings.members:serviceAccount:$runtimeAccount", '--format=value(bindings.role)')
if (-not $roles -or ($roles -split "`n") -notcontains 'roles/datastore.user') {
    Invoke-Change 'Let the gateway use Firestore (quota and entitlements databases)' @(
        'projects', 'add-iam-policy-binding', $projectId, "--member=serviceAccount:$runtimeAccount", '--role=roles/datastore.user', '--condition=None')
} else { Write-Host 'Runtime account already has Cloud Datastore User.' }

# --- 5. EU endpoint check (D2), then deploy ----------------------------------------------------------------------
if ($TranslationRegion -eq 'eu' -and -not $SkipEuCheck) {
    Write-Host ''
    Write-Host '# Check that the EU endpoint accepts the NMT model with one synthetic phrase (as the signed-in account)' -ForegroundColor Cyan
    if ($Apply) {
        $token = (& gcloud auth print-access-token).Trim()
        $body = @{ contents = @('hola amigo'); sourceLanguageCode = 'es'; targetLanguageCode = 'en'; mimeType = 'text/plain'
            model = "projects/$projectId/locations/europe-west1/models/general/nmt" } | ConvertTo-Json
        try {
            $answer = Invoke-RestMethod -Method Post -Uri "https://translate-eu.googleapis.com/v3/projects/$projectId/locations/europe-west1:translateText" `
                -Headers @{ Authorization = "Bearer $token"; 'x-goog-user-project' = $projectId } -ContentType 'application/json' -Body $body
            Write-Host ("EU endpoint answered: " + $answer.translations[0].translatedText) -ForegroundColor Green
        } catch {
            throw "The EU endpoint check failed ($($_.Exception.Message)). Rerun with -TranslationRegion global, or fix the project first."
        } finally { $token = $null }
    } else { Write-Host 'POST https://translate-eu.googleapis.com/v3/projects/<project>/locations/europe-west1:translateText  ("hola amigo", es -> en)' }
}

$settings = [ordered]@{
    AMK_ENTITLEMENTS_DATABASE = 'entitlements'
    AMK_SESSION_KID           = $sessionKid
    AMK_PLAY_PACKAGE          = $PlayPackage
    AMK_PLAY_CERT_DIGESTS     = $digestJson
    AMK_TRIAL_ALLOW_SANDBOX   = 'true'
    AMK_TRANSLATION_REGION    = $TranslationRegion
}
if ($until) { $settings['AMK_TESTER_PLUS_UNTIL'] = $until.UtcDateTime.ToString('yyyy-MM-ddTHH:mm:ssZ') }
$removals = @()
if (-not $until) { $removals += 'AMK_TESTER_PLUS_UNTIL' }
if ($FounderPlusLimit) { $settings['AMK_FOUNDER_PLUS_LIMIT'] = $FounderPlusLimit }
if ($allUntil) { $settings['AMK_PLUS_FOR_ALL_UNTIL'] = $allUntil.UtcDateTime.ToString('yyyy-MM-ddTHH:mm:ssZ') }
# '^@^' makes @ the separator, so the JSON value's commas stay intact.
$envArgument = '^@^' + (($settings.GetEnumerator() | ForEach-Object { $_.Key + '=' + $_.Value }) -join '@')
$deploy = @('run', 'deploy', $Service, '--source', $source, '--region', $Region, '--project', $projectId,
    '--max-instances=1', "--update-env-vars=$envArgument")
if ($removePlainTrialKey) { $removals += 'AMK_TRIAL_KEY' }
if ($removals.Count) { $deploy += '--remove-env-vars=' + ($removals -join ',') }
$deploy += "--update-secrets=AMK_SESSION_KEYS=amk-session-keys:latest,AMK_TRIAL_KEY=$trialSecretRef"
Invoke-Change "Build services/phrase-translation and deploy it as a new revision of $Service (same host)" $deploy
# A deploy does not move traffic that is pinned to a named revision (amk-owl-beta was, on 25 Nov 2026).
Invoke-Change "Send all traffic to the new revision" @('run', 'services', 'update-traffic', $Service, '--region', $Region, '--project', $projectId, '--to-latest')

# --- 6. Smoke checks (no credentials, no real text) ------------------------------------------------------------------
function Get-Status([string]$Path, [string]$Body, [hashtable]$Headers = @{}) {
    try {
        return (Invoke-WebRequest -UseBasicParsing -Method Post -Uri ($serviceUrl + $Path) -ContentType 'application/json' -Body $Body -Headers $Headers).StatusCode
    } catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        throw
    }
}
Write-Host ''
Write-Host '# Smoke checks: /session/challenge 200, /session with a malformed proof 400 (was 404), /translate without a token 401' -ForegroundColor Cyan
if ($Apply) {
    $checks = @(
        @('/session/challenge', '{}', 200),
        @('/session', '{"platform":"ios","appTransaction":"not-a-jws"}', 400),
        @('/session/refresh', '{"refresh":"x"}', 401),
        @('/translate', '{"text":"hola","source":"es","target":"en"}', 401)
    )
    $failed = 0
    foreach ($check in $checks) {
        $status = Get-Status $check[0] $check[1]
        $ok = $status -eq $check[2]
        if (-not $ok) { $failed++ }
        Write-Host ("  {0}: {1} (expected {2}) {3}" -f $check[0], $status, $check[2], $(if ($ok) { 'ok' } else { 'FAILED' }))
    }
    if ($failed) { throw "$failed smoke checks failed. Roll back with: $rollback" }
    Write-Host 'Gateway updated. Next: a TestFlight build and a Play closed-testing build open a session and show AMK Plus.' -ForegroundColor Green
} else {
    Write-Host ''
    Write-Host "Dry run: nothing changed. $($planned.Count) change steps above. Rerun with -Apply to make them." -ForegroundColor Yellow
}
