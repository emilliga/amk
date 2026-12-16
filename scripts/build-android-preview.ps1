param([string]$Sdk=$env:ANDROID_SDK_ROOT,[string]$Jdk=$env:JAVA_HOME,[string]$GradleCache)
$ErrorActionPreference='Stop'
if(-not $Sdk -or -not $Jdk){throw 'Pass -Sdk and -Jdk, or set ANDROID_SDK_ROOT and JAVA_HOME.'}
$project=Split-Path $PSScriptRoot
# Compile the native core and run its JVM regression gate first.
& (Join-Path $PSScriptRoot 'build.ps1') -Sdk $Sdk -Jdk $Jdk -Preview
if($LASTEXITCODE -ne 0){throw 'Native core gate failed.'}
$env:JAVA_HOME=$Jdk
$env:ANDROID_HOME=$Sdk
$env:AMK_TEST_KEYSTORE=Join-Path $project 'build\alpha.keystore'
if($GradleCache){$env:GRADLE_USER_HOME=$GradleCache}
$original=Get-Location
try{
    Set-Location $project
    & .\gradlew.bat assemblePreviewDebug --console=plain
    if($LASTEXITCODE -ne 0){throw 'Translation-enabled Gradle build failed.'}
    $listing=Get-Content -LiteralPath 'build/outputs/apk/preview/debug/output-metadata.json' -Raw | ConvertFrom-Json
    $source=Join-Path 'build/outputs/apk/preview/debug' $listing.elements[0].outputFile
    & (Join-Path $Sdk 'build-tools\36.0.0\apksigner.bat') verify --verbose $source
    if($LASTEXITCODE -ne 0){throw 'APK signature verification failed.'}
    & (Join-Path $PSScriptRoot 'verify-apk.ps1') -Apk (Join-Path $project $source)
    $destination=Join-Path $project ('build/AMK-'+$listing.elements[0].versionName+'-local-test.apk')
    Copy-Item -LiteralPath $source -Destination $destination -Force
    Write-Output ('Translation-enabled APK: '+$destination)
}finally{Set-Location $original}
