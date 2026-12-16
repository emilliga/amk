<#
Builds and upload-signs the Play bundle in the owner's own terminal. The passwords and the keystore
path are typed by the owner at the prompts; nothing secret is stored in this file, in the repository
or in the agent's context. The passwords are removed from the environment when the build ends.

    & .\scripts\play-bundle-interactive.ps1
#>
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
Set-Location $project
$env:AMK_PHRASE_TRANSLATION_HOST = 'amk-owl-beta-356122606661.europe-west1.run.app'
$env:AMK_CLOUD_PROJECT_NUMBER = '356122606661'
function Read-Secret([string]$label) {
    $secure = Read-Host $label -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringAuto($pointer) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
$keyStore = (Read-Host 'Path to the Play upload keystore (not alpha.keystore)').Trim('"', ' ')
$env:AMK_STORE_PASSWORD = Read-Secret 'Store password'
$env:AMK_KEY_PASSWORD = Read-Secret 'Key password'
try {
    & (Join-Path $PSScriptRoot 'build-play-bundle.ps1') -Sdk 'C:\Users\emili\AppData\Local\Android\Sdk' -Jdk 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot' -KeyStore $keyStore
    Write-Output 'Done. Tell Claude the bundle is signed.'
} finally {
    Remove-Item Env:AMK_STORE_PASSWORD, Env:AMK_KEY_PASSWORD -ErrorAction SilentlyContinue
}
