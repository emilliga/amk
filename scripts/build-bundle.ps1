param(
    [Parameter(Mandatory=$true)][string]$Bundletool,
    [Parameter(Mandatory=$true)][string]$Aapt2,
    [string]$Sdk=$env:ANDROID_SDK_ROOT,
    [string]$Jdk=$env:JAVA_HOME,
    [string]$KeyStore,
    [string]$KeyAlias,
    [string]$StorePasswordEnv='AMK_STORE_PASSWORD',
    [string]$KeyPasswordEnv='AMK_KEY_PASSWORD',
    [switch]$SkipApkBuild
)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot
if(-not $Sdk -or -not $Jdk){throw 'Pass -Sdk and -Jdk, or set ANDROID_SDK_ROOT and JAVA_HOME.'}
foreach($file in @($Bundletool,$Aapt2)){if(-not (Test-Path -LiteralPath $file -PathType Leaf)){throw "Tool not found: $file"}}
if($KeyStore){
    if(-not $KeyAlias -or -not (Test-Path -LiteralPath $KeyStore -PathType Leaf)){throw 'Signing requires an existing owner-controlled keystore and -KeyAlias.'}
    if(-not [Environment]::GetEnvironmentVariable($StorePasswordEnv) -or -not [Environment]::GetEnvironmentVariable($KeyPasswordEnv)){throw 'Set the signing password environment variables before building.'}
    if([IO.Path]::GetFileName($KeyStore) -eq 'alpha.keystore'){throw 'The development key must never sign a Play upload.'}
}
function Invoke-Tool([string]$exe,[string[]]$toolArgs){
    & $exe @toolArgs
    if($LASTEXITCODE -ne 0){throw "$exe failed with exit code $LASTEXITCODE"}
}
if(-not $SkipApkBuild){& (Join-Path $PSScriptRoot 'build.ps1') -Sdk $Sdk -Jdk $Jdk}
$build=Join-Path $project 'build'
$bundle=Join-Path $build 'bundle'
New-Item -ItemType Directory -Force -Path $bundle | Out-Null
$java=Join-Path $Jdk 'bin/java.exe'
$javaTemp=Join-Path $bundle 'temp'
New-Item -ItemType Directory -Force -Path $javaTemp | Out-Null
$manifest=Join-Path $project 'AndroidManifest.xml'
[xml]$manifestXml=Get-Content -LiteralPath $manifest
$version=$manifestXml.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$proto=Join-Path $bundle 'resources.apk'
# Maven AAPT2 is required; Android SDK AAPT2 is not the supported bundle compiler.
Invoke-Tool $Aapt2 @('compile','--dir',(Join-Path $project 'res'),'-o',(Join-Path $bundle 'compiled.zip'))
Invoke-Tool $Aapt2 @('link','--proto-format','-o',$proto,'-I',(Join-Path $Sdk 'platforms/android-36/android.jar'),'--manifest',$manifest,(Join-Path $bundle 'compiled.zip'))
Add-Type -AssemblyName System.IO.Compression.FileSystem
$module=Join-Path $bundle 'base.zip'
if(Test-Path -LiteralPath $module){Remove-Item -LiteralPath $module}
$source=[IO.Compression.ZipFile]::OpenRead($proto)
$zip=[IO.Compression.ZipFile]::Open($module,[IO.Compression.ZipArchiveMode]::Create)
try {
    foreach($entry in $source.Entries){
        if($entry.FullName.EndsWith('/')){continue}
        $name=$entry.FullName.Replace('\','/')
        if($name -eq 'AndroidManifest.xml'){$name='manifest/AndroidManifest.xml'}
        $dest=$zip.CreateEntry($name)
        $input=$entry.Open();$output=$dest.Open()
        try{$input.CopyTo($output)}finally{$input.Dispose();$output.Dispose()}
    }
    $dex=Join-Path $build 'dex/classes.dex'
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$dex,'dex/classes.dex') | Out-Null
    $assets=Join-Path $project 'assets'
    foreach($file in Get-ChildItem -LiteralPath $assets -Recurse -File | Where-Object { $_.Name -notlike 'lexicon-*' }){
        $name='assets/'+[IO.Path]::GetRelativePath($assets,$file.FullName).Replace('\','/')
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$file.FullName,$name) | Out-Null
    }
}finally{$zip.Dispose();$source.Dispose()}
$unsigned=Join-Path $bundle ("AMK-$version-unsigned.aab")
Invoke-Tool $java @("-Djava.io.tmpdir=$javaTemp",'-jar',$Bundletool,'build-bundle',"--modules=$module","--output=$unsigned",'--overwrite')
Invoke-Tool $java @("-Djava.io.tmpdir=$javaTemp",'-jar',$Bundletool,'validate',"--bundle=$unsigned")
$result=$unsigned
if($KeyStore){
    $result=Join-Path $bundle ("AMK-$version-upload.aab")
    Copy-Item -LiteralPath $unsigned -Destination $result
    Invoke-Tool (Join-Path $Jdk 'bin/jarsigner.exe') @('-keystore',$KeyStore,'-storepass:env',$StorePasswordEnv,'-keypass:env',$KeyPasswordEnv,$result,$KeyAlias)
    Invoke-Tool (Join-Path $Jdk 'bin/jarsigner.exe') @('-verify',$result)
    Invoke-Tool $java @("-Djava.io.tmpdir=$javaTemp",'-jar',$Bundletool,'validate',"--bundle=$result")
}else{Write-Warning 'Unsigned validation artifact only. Supply the owner upload key for Play submission.'}
# Reuse exhaustive asset hash verification against the base module inside the bundle.
& (Join-Path $PSScriptRoot 'verify-apk.ps1') -Apk $result -AssetPrefix 'base/assets/'
Get-FileHash -LiteralPath $result -Algorithm SHA256
Write-Output "Bundle: $result"
