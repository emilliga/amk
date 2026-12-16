<#
.SYNOPSIS
  One command for an Android test release (rcNN): checks, the Preview build with cloud translation, artifact checks,
  and optionally the Pixel install and the delivery copy. It replaces the per-version build scripts.

  Steps, stopping at the first failure:
    1. doctor.ps1 (with -Device when installing)
    2. optional version bump (-Bump): AndroidManifest.xml and build.gradle, committed on its own
    3. guardrails, the Python test files, the gateway's node tests
    4. build-android-preview.ps1 with the cloud environment
    5. the APK's SHA-256 read three times (twice from the file, once from the Gradle output) and compared
    6. apksigner: the tester certificate; aapt2: the expected versionCode and versionName
    7. -Install (only with the owner's OK for this build): adb install -r, pull base.apk back and compare its hash,
       check the default IME is unchanged, launch, and check the crash buffer and ANRs
    8. -Deliver: copy the APK to the delivery folder and hash the copy twice

  Writing the release notes, the delivery README and the handover entry stays with the coordinator.
  The script prints a summary to paste into the notes. The full log is in %TEMP%\amk-<version>.log.

.EXAMPLE
  ./scripts/release-android.ps1 -Version rc46 -Code 51 -Bump                     # bump, check and build
  ./scripts/release-android.ps1 -Version rc46 -Code 51 -Install -Deliver         # after the owner's OK: install and deliver
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidatePattern('^rc\d+$')][string]$Version,
    [Parameter(Mandatory = $true)][int]$Code,
    [switch]$Bump,
    [switch]$Install,
    [switch]$Deliver,
    [string]$Serial = '51211FDAP000QX',
    [string]$DeliveryFolder = 'C:\Users\emili\Documents\DAPS\AMK\App',
    [string]$Sdk = $(if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }),
    [string]$Jdk = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot' }),
    [string]$TranslationHost = 'amk-owl-beta-356122606661.europe-west1.run.app',
    [string]$CloudProjectNumber = '356122606661',
    [string]$TesterCertSha256 = 'c2208c3125483ee3684c99c1f245ee1e8bc6331f51bec898fadfa710e2348252',
    [string[]]$PythonTests = @('origin_order', 'ios_target_sources', 'origin_tables', 'devanagari_mirror', 'japanese_mirror', 'localization', 'chinese_frequency',
        'shared_dictionary', 'common_dictionary', 'ios_dictionary_fallback', 'language_packs_v2', 'direct_translation', 'sense_bridges',
        'translation_quality', 'translation_contamination', 'dictionary', 'lexicon_model', 'language_packs', 'language_packs_v10', 'alphabet_switch_shift', 'ios_testflight_group', 'arabic_pack', 'latin_enrichment', 'vietnamese_pack', 'telex', 'nordic_pack', 'origins_enrichment', 'thai_text', 'thai_pack', 'nahuatl_pack', 'maya_pack', 'subtitle_cleanup', 'owner_2026_12_15', 'second_batch_pack', 'hangul_input', 'galaxy_store', 'handover')
)
# A trailing backslash (JAVA_HOME often has one) would escape the closing quote when passed to another script.
$Sdk = $Sdk.TrimEnd('\'); $Jdk = $Jdk.TrimEnd('\')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot
Set-Location $repo
$name = "1.0.0-$Version"
$apk = Join-Path $repo "build\AMK-$name-local-test.apk"
$log = Join-Path $env:TEMP "amk-$Version.log"
"start $(Get-Date -Format s) $name ($Code)" | Out-File $log -Encoding utf8
$package = 'com.emili.adaptivekeyboard.preview'
$summary = [System.Collections.Generic.List[string]]::new()

function Write-Step([string]$Text) { Write-Output "== $Text"; "== $Text" | Out-File $log -Append -Encoding utf8 }
function Stop-Release([string]$Text) { Write-Output "FAILED: $Text (log: $log)"; "FAILED: $Text" | Out-File $log -Append -Encoding utf8; exit 1 }
function Invoke-Logged([scriptblock]$Block, [string]$What) {
    # Windows PowerShell's *>> appends UTF-16 to this UTF-8 log, so pipe through Out-File instead.
    $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    & $Block 2>&1 | ForEach-Object { "$_" } | Out-File $log -Append -Encoding utf8
    $code = $LASTEXITCODE; $ErrorActionPreference = $previous
    if ($code -ne 0) { Stop-Release "$What (exit $code)" }
}
function Get-Sha([string]$Path) { (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant() }

Write-Step 'doctor'
$doctorArgs = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'doctor.ps1'), '-Sdk', $Sdk, '-Jdk', $Jdk)
if ($Install) { $doctorArgs += @('-Device', '-Serial', $Serial) }
& powershell @doctorArgs
if ($LASTEXITCODE -ne 0) { Stop-Release 'doctor' }

$manifest = Join-Path $repo 'AndroidManifest.xml'
$gradle = Join-Path $repo 'build.gradle'
if ($Bump) {
    Write-Step "bump to $name ($Code)"
    $m = Get-Content $manifest -Raw
    $m2 = [regex]::Replace($m, 'android:versionCode="\d+" android:versionName="[^"]*"', "android:versionCode=""$Code"" android:versionName=""$name""")
    $g = Get-Content $gradle -Raw
    $g2 = [regex]::Replace([regex]::Replace($g, '(?m)^(\s*)versionCode \d+\s*$', "`${1}versionCode $Code"), "(?m)^(\s*)versionName '[^']*'", "`${1}versionName '$name'")
    if ($m2 -eq $m -or $g2 -eq $g) { Stop-Release 'version bump: the patterns did not match, or the version is already set' }
    [IO.File]::WriteAllText($manifest, $m2); [IO.File]::WriteAllText($gradle, $g2)
    git add AndroidManifest.xml build.gradle
    git -c user.name=DAPS -c user.email=156463796+emilliga@users.noreply.github.com commit -q -m "Bump Android to $name ($Code)`n`nCo-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>" -- AndroidManifest.xml build.gradle
    if ($LASTEXITCODE -ne 0) { Stop-Release 'bump commit' }
}
if ((Get-Content $manifest -Raw) -notmatch "android:versionCode=""$Code"" android:versionName=""$([regex]::Escape($name))""") {
    Stop-Release "AndroidManifest.xml is not at $name ($Code). Pass -Bump."
}

Write-Step 'guardrails'
Invoke-Logged { powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'guardrails.ps1') } 'guardrails'

$python = @($env:AMK_PYTHON, (Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe')) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
Write-Step "python tests ($($PythonTests.Count))"
$env:PYTHONIOENCODING = 'utf-8'
foreach ($t in $PythonTests) {
    $file = Join-Path $repo "tests\${t}_test.py"
    if (-not (Test-Path $file)) { Stop-Release "missing test file tests\${t}_test.py" }
    Invoke-Logged { & $python -I -X utf8 $file } "python test $t"
}
$summary.Add("Python: $($PythonTests.Count) test files pass")

Write-Step 'gateway node tests'
$node = Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe'
if (-not (Test-Path $node)) { $node = 'node' }
Push-Location (Join-Path $repo 'services\phrase-translation')
try { Invoke-Logged { & $node --test (Get-ChildItem *.test.mjs).Name } 'gateway node tests' } finally { Pop-Location }
$nodeLine = Select-String -Path $log -Pattern 'pass (\d+)\s*$' -Encoding utf8 | Select-Object -Last 1
$nodePass = if ($nodeLine) { $nodeLine.Matches[0].Groups[1].Value } else { 'all' }
$summary.Add("Gateway: $nodePass node tests pass")

Write-Step 'Preview build with cloud translation'
$env:AMK_PHRASE_TRANSLATION_HOST = $TranslationHost
$env:AMK_CLOUD_PROJECT_NUMBER = $CloudProjectNumber
Invoke-Logged { powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'build-android-preview.ps1') -Sdk $Sdk -Jdk $Jdk } 'Preview build'
$jvm = @(Select-String -Path $log -Pattern 'checks passed' -Encoding utf8 | ForEach-Object { $_.Line.Trim() })
$summary.Add("JVM: $($jvm.Count) suites pass")

Write-Step 'artifact checks'
if (-not (Test-Path $apk)) { Stop-Release "no APK at $apk" }
$gradleApk = Get-ChildItem (Join-Path $repo 'build\outputs\apk\preview\debug') -Filter *.apk | Select-Object -First 1
$h1 = Get-Sha $apk; $h2 = Get-Sha $apk; $h3 = Get-Sha $gradleApk.FullName
if ($h1 -ne $h2 -or $h1 -ne $h3) { Stop-Release "hash reads differ: $h1 / $h2 / $h3 (faulty RAM? rebuild)" }
$size = (Get-Item $apk).Length
$env:JAVA_HOME = $Jdk
$certs = & (Join-Path $Sdk 'build-tools\36.0.0\apksigner.bat') verify --print-certs $apk 2>$null
if (-not ($certs -match "SHA-256 digest: $TesterCertSha256")) { Stop-Release 'signing certificate is not the tester key' }
$badging = (& (Join-Path $Sdk 'build-tools\36.0.0\aapt2.exe') dump badging $apk | Select-Object -First 1)
if ($badging -notmatch "versionCode='$Code' versionName='$([regex]::Escape($name))'") { Stop-Release "APK version is not $name ($Code): $badging" }
$summary.Add("APK: AMK-$name-local-test.apk, $($size.ToString('N0', [Globalization.CultureInfo]::InvariantCulture)) bytes, SHA-256 $h1 (read 3 times), tester certificate, $package $Code")

if ($Install) {
    Write-Step "install on $Serial"
    $adb = Join-Path $Sdk 'platform-tools\adb.exe'
    $before = ((& $adb -s $Serial shell dumpsys package $package) | Select-String 'versionName=' | Select-Object -First 1).ToString().Trim()
    $imeBefore = (& $adb -s $Serial shell settings get secure default_input_method).Trim()
    & $adb -s $Serial logcat -b crash -c
    Invoke-Logged { & $adb -s $Serial install -r $apk } 'adb install -r'
    $path = ((& $adb -s $Serial shell pm path $package) | Select-Object -First 1) -replace '^package:', ''
    $pulled = Join-Path $env:TEMP "amk-$Version-base.apk"
    Invoke-Logged { & $adb -s $Serial pull $path.Trim() $pulled } 'pull base.apk'
    if ((Get-Sha $pulled) -ne $h1) { Stop-Release 'the installed base.apk does not match the build' }
    $imeAfter = (& $adb -s $Serial shell settings get secure default_input_method).Trim()
    # monkey prints its arguments on stderr; redirect on the device so PowerShell 5.1 sees no native stderr (rc45).
    & $adb -s $Serial shell "monkey -p $package -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"
    Start-Sleep -Seconds 4
    $running = (& $adb -s $Serial shell pidof $package)
    $crash = @(& $adb -s $Serial logcat -b crash -d)
    $anr = @((& $adb -s $Serial shell dumpsys activity anr) | Select-String 'adaptivekeyboard')
    if (-not $running) { Stop-Release 'the app is not running after launch' }
    if ($crash.Count -gt 0) { Stop-Release "crash buffer not empty: $($crash | Select-Object -First 3)" }
    if ($anr.Count -gt 0) { Stop-Release 'ANR recorded for AMK' }
    $imeNote = if ($imeAfter -eq $imeBefore) { 'default IME unchanged' } else { "default IME CHANGED from $imeBefore to $imeAfter" }
    $summary.Add("Pixel ${Serial}: $before -> $name ($Code) with adb install -r; pulled base.apk matches; $imeNote; launched, empty crash buffer, no ANR")
}

if ($Deliver) {
    Write-Step "deliver to $DeliveryFolder"
    if (-not (Test-Path $DeliveryFolder)) { Stop-Release "delivery folder not found: $DeliveryFolder (record delivery as pending)" }
    $target = Join-Path $DeliveryFolder (Split-Path $apk -Leaf)
    Copy-Item $apk $target -Force
    if ((Get-Sha $target) -ne $h1 -or (Get-Sha $target) -ne $h1) { Stop-Release 'the delivered copy does not match the build' }
    $summary.Add("Delivered: $target, hash checked twice. Still to do: release notes, the delivery README, the handover entry, commit and push, then the notepad closeout: record this version under Release history in issue #1, clear its shipped items and recalculate the score (owner rule, 3 Dec 2026).")
}

"done $(Get-Date -Format s)" | Out-File $log -Append -Encoding utf8
Write-Output ''
Write-Output "Release $name ($Code) ready. Summary for the notes:"
$summary | ForEach-Object { Write-Output "- $_" }
Write-Output "Log: $log"
