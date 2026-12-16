<#
.SYNOPSIS
  Pre-flight check before a long job: a release build, a pack build, a deploy or a device run.
  It only reads, and changes nothing. It prints one OK / WARN / FAIL line per check and exits 1 if anything FAILs.

.EXAMPLE
  ./scripts/doctor.ps1                      # toolchain, disk, git
  ./scripts/doctor.ps1 -Device -MinFreeGB 12 # also the Pixel over adb, and 12 GB free (for example before a pack build)
  ./scripts/doctor.ps1 -Cloud                # also the gcloud and gh sign-ins (before a deploy or a release upload)
#>
[CmdletBinding()]
param(
    [double]$MinFreeGB = 5,
    [switch]$Device,
    [string]$Serial = '51211FDAP000QX',
    [switch]$Cloud,
    [string]$Sdk = $(if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }),
    [string]$Jdk = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot' })
)
# A trailing backslash (JAVA_HOME often has one) would escape the closing quote when passed to another script.
$Sdk = $Sdk.TrimEnd('\'); $Jdk = $Jdk.TrimEnd('\')
$ErrorActionPreference = 'Continue'
$repo = Split-Path $PSScriptRoot
$script:failed = 0
function Out-Check([string]$Level, [string]$Name, [string]$Detail) {
    if ($Level -eq 'FAIL') { $script:failed++ }
    Write-Output ('{0,-4} {1,-14} {2}' -f $Level, $Name, $Detail)
}

# Disk: v8 needed 8-10 GB and stopped on a full disk.
$drive = (Get-Item $repo).PSDrive
$free = [math]::Round($drive.Free / 1GB, 1)
if ($free -ge $MinFreeGB) { Out-Check 'OK' 'disk' "$free GB free on $($drive.Name): (need $MinFreeGB)" }
else { Out-Check 'FAIL' 'disk' "$free GB free on $($drive.Name):, below $MinFreeGB GB. Ask the owner before deleting anything." }

# Python: the same lookup as guardrails.ps1 (plain `python` is often the Windows Store stub).
$python = $null
foreach ($c in @($env:AMK_PYTHON, (Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'),
                 (Join-Path $env:LOCALAPPDATA 'Programs\Python\Python313\python.exe'), (Join-Path $env:LOCALAPPDATA 'Programs\Python\Python312\python.exe'))) {
    if ($c -and (Test-Path $c)) { $python = $c; break }
}
if ($python) { Out-Check 'OK' 'python' $python } else { Out-Check 'FAIL' 'python' 'No Python 3.8+ found; set AMK_PYTHON.' }

$node = Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe'
if (Test-Path $node) { Out-Check 'OK' 'node' $node } elseif (Get-Command node -ErrorAction SilentlyContinue) { Out-Check 'OK' 'node' (Get-Command node).Source }
else { Out-Check 'WARN' 'node' 'Not found: the gateway tests will not run.' }

if (Test-Path (Join-Path $Jdk 'bin\javac.exe')) { Out-Check 'OK' 'jdk' $Jdk } else { Out-Check 'FAIL' 'jdk' "No javac under $Jdk; pass -Jdk." }
$buildTools = Join-Path $Sdk 'build-tools\36.0.0'
if (Test-Path (Join-Path $buildTools 'apksigner.bat')) { Out-Check 'OK' 'android-sdk' $Sdk } else { Out-Check 'FAIL' 'android-sdk' "No build-tools 36.0.0 under $Sdk; pass -Sdk." }

# Git: say what is uncommitted, so a long job never starts on top of unsaved work by surprise.
Push-Location $repo
$branch = (git branch --show-current) 2>$null
$dirty = @(git status --porcelain 2>$null)
git fetch -q origin 2>$null
$behind = (git rev-list --count "HEAD..origin/$branch" 2>$null)
Pop-Location
$detail = "branch $branch, $($dirty.Count) uncommitted path(s)"
if ($behind -and [int]$behind -gt 0) { Out-Check 'WARN' 'git' "$detail, $behind commit(s) behind origin: pull first." }
elseif ($dirty.Count) { Out-Check 'WARN' 'git' "$detail. Make sure they are meant to stay out of the build." }
else { Out-Check 'OK' 'git' $detail }

if ($Device) {
    $adb = Join-Path $Sdk 'platform-tools\adb.exe'
    if (-not (Test-Path $adb)) { Out-Check 'FAIL' 'adb' "Not found under $Sdk." }
    else {
        $line = (& $adb devices) | Where-Object { $_ -match "^$Serial\s" }
        if (-not $line) { Out-Check 'FAIL' 'device' "$Serial not connected. Mark device verification pending." }
        elseif ($line -notmatch '\sdevice$') { Out-Check 'FAIL' 'device' "$Serial is '$(($line -split '\s+')[1])': ask the owner to authorize USB debugging." }
        else {
            $model = (& $adb -s $Serial shell getprop ro.product.model).Trim()
            $version = ((& $adb -s $Serial shell dumpsys package com.emili.adaptivekeyboard.preview) | Select-String -Pattern 'versionName=' | Select-Object -First 1).ToString().Trim()
            $ime = (& $adb -s $Serial shell settings get secure default_input_method).Trim()
            Out-Check 'OK' 'device' "$Serial $model, AMK (preview package) $version, IME $ime"
        }
    }
}

if ($Cloud) {
    if (Get-Command gh -ErrorAction SilentlyContinue) {
        gh auth status *> $null
        if ($LASTEXITCODE -eq 0) { Out-Check 'OK' 'gh' 'Signed in.' } else { Out-Check 'FAIL' 'gh' 'Not signed in: the owner runs `gh auth login`.' }
    } else { Out-Check 'FAIL' 'gh' 'GitHub CLI not installed.' }
    $gcloud = Join-Path $env:LOCALAPPDATA 'Google\Cloud SDK\google-cloud-sdk\bin\gcloud.cmd'
    if (Test-Path $gcloud) {
        $account = (& $gcloud auth list --filter=status:ACTIVE --format='value(account)' 2>$null)
        if ($account) { Out-Check 'OK' 'gcloud' 'Signed in.' } else { Out-Check 'FAIL' 'gcloud' 'No active account: the owner runs `gcloud auth login`.' }
    } else { Out-Check 'WARN' 'gcloud' 'Cloud SDK not found: deploys will not run.' }
}

if ($script:failed) { Write-Output "Doctor: $($script:failed) check(s) failed. Fix them before starting the long job."; exit 1 }
Write-Output 'Doctor: ready.'
