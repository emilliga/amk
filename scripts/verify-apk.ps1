param([Parameter(Mandatory=$true)][string]$Apk,[string]$AssetPrefix='assets/')
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
Add-Type -AssemblyName System.IO.Compression,System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($Apk)
try {
    $names = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::Ordinal)
    foreach ($entry in $archive.Entries) {
        if ($entry.FullName.Contains('\') -or -not $names.Add($entry.FullName)) { throw "Invalid or duplicate APK path: $($entry.FullName)" }
    }
    $expected = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::Ordinal)
    $assetRoot = Join-Path $project 'assets'
    foreach ($file in Get-ChildItem -LiteralPath $assetRoot -Recurse -File | Where-Object { $_.Name -notlike 'lexicon-*' }) {
        $relative = $file.FullName.Substring($assetRoot.Length).TrimStart('\').Replace('\','/')
        $name = $AssetPrefix + $relative
        [void]$expected.Add($name)
        $entry = $archive.GetEntry($name)
        # iOS-only emoji files: the Gradle build excludes them (build.gradle prepareAmkAssets); if packaged, they must still match.
        if (-not $entry -and $relative -in @('emoji-grid.json','emoji-search.txt')) { continue }
        if (-not $entry -or $entry.Length -ne $file.Length) { throw "Missing or incorrect APK asset size: $name" }
        $stream = $entry.Open()
        $sha = [System.Security.Cryptography.SHA256]::Create()
        try { $actual = [System.BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-','') }
        finally { $stream.Dispose(); $sha.Dispose() }
        if ($actual -ne (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash) { throw "APK asset hash mismatch: $name" }
    }
    foreach ($entry in $archive.Entries) {
        if ($entry.FullName.StartsWith($AssetPrefix) -and -not $entry.FullName.EndsWith('/') -and -not $expected.Contains($entry.FullName) -and $entry.FullName -notin @(($AssetPrefix+'dexopt/baseline.prof'),($AssetPrefix+'dexopt/baseline.profm'))) { throw "Unexpected package asset: $($entry.FullName)" }
    }
    Write-Output ("Verified SHA-256 and size for all {0} APK assets." -f $expected.Count)
} finally { $archive.Dispose() }
