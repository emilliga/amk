param([string]$Sdk,[string]$Jdk,[string]$Adb,[string]$Serial='emulator-5582',[switch]$BuildOnly)
$ErrorActionPreference='Stop'
$env:JAVA_HOME=$Jdk
$project=Split-Path $PSScriptRoot
$build=Join-Path $project 'build\feature-tests'
New-Item -ItemType Directory -Force $build,"$build\classes","$build\dex" | Out-Null
$env:TEMP=$build
$env:TMP=$build
$jar=Join-Path $Sdk 'platforms\android-36\android.jar'
$bt=Join-Path $Sdk 'build-tools\36.0.0'
function Checked([string]$exe,[string[]]$arguments){ & $exe @arguments; if($LASTEXITCODE -ne 0){throw "$exe failed: $LASTEXITCODE"} }
Checked "$Jdk\bin\javac.exe" @('-encoding','UTF-8','--release','8','-cp',"$jar;$project\build\classes",'-d',"$build\classes","$project\tests\android\AndroidFeaturesTest.java")
Checked "$Jdk\bin\jar.exe" @('cf',"$build\tests.jar",'-C',"$build\classes",'.')
Checked "$bt\d8.bat" @('--lib',$jar,'--classpath',"$project\build\classes.jar",'--min-api','26','--output',"$build\dex","$build\tests.jar")
Checked "$bt\aapt2.exe" @('link','-o',"$build\unsigned.apk",'-I',$jar,'--manifest',"$project\tests\android\AndroidManifest.xml")
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::Open("$build\unsigned.apk",[IO.Compression.ZipArchiveMode]::Update)
try{[IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$build\dex\classes.dex",'classes.dex') | Out-Null}finally{$zip.Dispose()}
Checked "$bt\zipalign.exe" @('-f','4',"$build\unsigned.apk","$build\aligned.apk")
Checked "$bt\apksigner.bat" @('sign','--ks',"$project\build\alpha.keystore",'--ks-pass','pass:android','--out',"$build\tests.apk","$build\aligned.apk")
if($BuildOnly){Write-Output 'Android feature-test APK compiled; device execution skipped.';return}
Checked $Adb @('-s',$Serial,'install','-r',"$build\tests.apk")
$result=& $Adb -s $Serial shell am instrument -w com.emili.amk.tests/com.emili.adaptivekeyboard.AndroidFeaturesTest
$result | Write-Output
if($LASTEXITCODE -ne 0 -or ($result -join "`n") -notmatch 'AMK Android features: \d+ checks passed'){throw 'Android feature tests failed or did not finish.'}
