param(
    [Parameter(Mandatory=$true)][string]$Sdk,
    [Parameter(Mandatory=$true)][string]$Jdk,
    [Parameter(Mandatory=$true)][string]$KeyStore,
    [string]$KeyAlias='amk-upload',
    [string]$StorePasswordEnv='AMK_STORE_PASSWORD',
    [string]$KeyPasswordEnv='AMK_KEY_PASSWORD',
    [string]$GradleCache
)
$ErrorActionPreference='Stop'
if(-not (Test-Path -LiteralPath $KeyStore -PathType Leaf) -or [IO.Path]::GetFileName($KeyStore) -eq 'alpha.keystore'){throw 'An existing Play upload keystore is required.'}
if(-not [Environment]::GetEnvironmentVariable($StorePasswordEnv) -or -not [Environment]::GetEnvironmentVariable($KeyPasswordEnv)){throw 'Set upload password environment variables before building.'}
$project=Split-Path $PSScriptRoot
$env:JAVA_HOME=$Jdk
$env:ANDROID_HOME=$Sdk
if($GradleCache){$env:GRADLE_USER_HOME=$GradleCache}
$original=Get-Location
try{
    Set-Location $project
    & ./gradlew.bat bundleStoreRelease --console=plain --write-locks
    if($LASTEXITCODE -ne 0){throw 'Play bundle build failed.'}
    $source=Join-Path $project 'build/outputs/bundle/storeRelease/AMK-store-release.aab'
    if(-not (Test-Path -LiteralPath $source)){
        $bundles=@(Get-ChildItem -LiteralPath 'build/outputs/bundle/storeRelease' -Filter '*.aab')
        if($bundles.Count -ne 1){throw 'Expected exactly one store release bundle.'}
        $source=$bundles[0].FullName
    }
    [xml]$manifest=Get-Content -LiteralPath 'AndroidManifest.xml'
    $version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
    $result=Join-Path $project "build/AMK-$version-upload.aab"
    Copy-Item -LiteralPath $source -Destination $result -Force
    & (Join-Path $Jdk 'bin/jarsigner.exe') -keystore $KeyStore -storepass:env $StorePasswordEnv -keypass:env $KeyPasswordEnv $result $KeyAlias
    if($LASTEXITCODE -ne 0){throw 'Upload signing failed.'}
    & (Join-Path $Jdk 'bin/jarsigner.exe') -verify $result
    if($LASTEXITCODE -ne 0){throw 'Upload signature verification failed.'}
    & (Join-Path $PSScriptRoot 'verify-apk.ps1') -Apk $result -AssetPrefix 'base/assets/'
    Get-FileHash -LiteralPath $result -Algorithm SHA256
    Write-Output "Play upload bundle: $result"
}finally{Set-Location $original}
