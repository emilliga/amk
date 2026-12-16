param(
    [string]$Sdk = $env:ANDROID_SDK_ROOT,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$BuildTools = '36.0.0',
    [string]$Platform = 'android-36',
    [switch]$Preview
)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
if (-not $Sdk -or -not $Jdk) { throw 'Set ANDROID_SDK_ROOT and JAVA_HOME, or pass -Sdk and -Jdk.' }
$bt = Join-Path $Sdk ('build-tools\' + $BuildTools)
$androidJar = Join-Path $Sdk ('platforms\' + $Platform + '\android.jar')
$env:JAVA_HOME = $Jdk
$env:PATH = (Join-Path $Jdk 'bin') + ';' + $env:PATH
[xml]$manifestXml=Get-Content -LiteralPath (Join-Path $project 'AndroidManifest.xml')
$version=$manifestXml.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$apkName="AMK-$version.apk"
$build = Join-Path $project 'build'
New-Item -ItemType Directory -Force -Path $build, (Join-Path $build 'classes'), (Join-Path $build 'dex'), (Join-Path $build 'tests') | Out-Null
$manifest = Join-Path $project 'AndroidManifest.xml'
if ($Preview) {
    # A separate package can be installed beside the Play-signed app without losing data.
    $apkName="AMK-$version-core-test.apk"
    $manifestXml.manifest.SetAttribute('package','com.emili.adaptivekeyboard.preview')
    $androidNamespace='http://schemas.android.com/apk/res/android'
    [void]$manifestXml.manifest.application.SetAttribute('label',$androidNamespace,'AMK')
    foreach ($component in $manifestXml.manifest.application.ChildNodes) {
        if ($component -isnot [System.Xml.XmlElement]) { continue }
        $className=$component.GetAttribute('name',$androidNamespace)
        if ($className.StartsWith('.')) { [void]$component.SetAttribute('name',$androidNamespace,('com.emili.adaptivekeyboard'+$className)) }
        if ($component.LocalName -eq 'service') { [void]$component.SetAttribute('label',$androidNamespace,'AMK') }
    }
    $previewDirectory=Join-Path $build 'preview'
    New-Item -ItemType Directory -Force -Path $previewDirectory | Out-Null
    $manifest=Join-Path $previewDirectory 'AndroidManifest.xml'
    [IO.File]::WriteAllText($manifest,$manifestXml.OuterXml,[Text.UTF8Encoding]::new($false))
}
$classCache = [System.IO.Path]::GetFullPath((Join-Path $build 'classes'))
$buildRoot = [System.IO.Path]::GetFullPath($build) + [System.IO.Path]::DirectorySeparatorChar
if (-not $classCache.StartsWith($buildRoot,[System.StringComparison]::OrdinalIgnoreCase)) { throw 'Invalid class cache path' }
Get-ChildItem -LiteralPath $classCache -Filter '*.class' -Recurse -File | ForEach-Object { Remove-Item -LiteralPath $_.FullName }
$buildTemp = Join-Path $build 'temp'
New-Item -ItemType Directory -Force -Path $buildTemp | Out-Null
$env:TEMP = $buildTemp
$env:TMP = $buildTemp
function Run-Checked([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed with exit code $LASTEXITCODE" }
}
$javac = Join-Path $Jdk 'bin\javac.exe'
$java = Join-Path $Jdk 'bin\java.exe'
$testSources=@('RGBBrightness','LanguageStatus','OwlLayout','KeyTouchGeometry','LanguageEngine','PackDownload','WordContext','NavigationSpace','CompletionState','CompletionTimeline','SuggestionRanking','RepeatDelete','WordReplacement','TypingPolicy','DeletionUnit','EmojiCatalog','SuggestionEdit','EditMemory','ConversationPolicy','EmojiPolicy','KeyboardLayout','ColorPaletteLibrary','PhraseContext','TranslationSensePolicy','DetailText','EdgeBackGesture','CloudPolicy','LanguageDetector','TypoSuggestions','WordLearner','PaletteContrast','DirectTranslations','MeaningText','SpeechPolicy','WordSources','ChineseInput','ChinesePairs','SensitiveTerms','OriginOrder','TranslationLanguages','OwlTargets','UndoHistory','AttributionLayout','WordErase','OwlButton','LibraryBuild','AppUpdate','Disclosure','JapaneseInput','CompletionTiming','TutorialTimeline','HanText','OriginEditions','Devanagari','MachineTranslation','RatePrompt','MlKitStart','ArabicClitics','Telex','ThaiText','LanguageMenu','DetailLanguage','OriginGroups','HangulInput','Bengali') | ForEach-Object { Join-Path $project ('src\com\emili\adaptivekeyboard\'+$_+'.java') }
Run-Checked $javac (@('-encoding','UTF-8','--release','8','-d',(Join-Path $build 'tests'))+$testSources+@((Join-Path $project 'tests\LanguageEngineTest.java'),(Join-Path $project 'tests\TesterUpgradeTest.java'),(Join-Path $project 'tests\KeyTouchGeometryTest.java'),(Join-Path $project 'tests\LanguagePackInputTest.java'),(Join-Path $project 'tests\PackDownloadTest.java'),(Join-Path $project 'tests\KeyboardFeaturesTest.java'),(Join-Path $project 'tests\TypoAndLanguageTest.java'),(Join-Path $project 'tests\WordLearnerTest.java'),(Join-Path $project 'tests\DirectTranslationsTest.java'),(Join-Path $project 'tests\MeaningTextTest.java'),(Join-Path $project 'tests\NewLanguagesTest.java'),(Join-Path $project 'tests\FoldVectorsTest.java'),(Join-Path $project 'tests\ChineseInputTest.java'),(Join-Path $project 'tests\SensitiveTermsTest.java'),(Join-Path $project 'tests\OriginOrderTest.java'),(Join-Path $project 'tests\Rc41FeedbackTest.java'),(Join-Path $project 'tests\TutorialTimelineTest.java'),(Join-Path $project 'tests\Rc42FeedbackTest.java'),(Join-Path $project 'tests\OriginEditionsTest.java'),(Join-Path $project 'tests\DevanagariTest.java'),(Join-Path $project 'tests\Rc43FeedbackTest.java'),(Join-Path $project 'tests\JapaneseInputTest.java'),(Join-Path $project 'tests\Rc44FeedbackTest.java'),(Join-Path $project 'tests\WordTranslationFixesTest.java'),(Join-Path $project 'tests\FormLemmaOrderTest.java'),(Join-Path $project 'tests\Rc45FeedbackTest.java'),(Join-Path $project 'tests\Rc46FeedbackTest.java'),(Join-Path $project 'tests\Rc49FeedbackTest.java'),(Join-Path $project 'tests\UpdateButtonTest.java'),(Join-Path $project 'tests\Rc54FeedbackTest.java'),(Join-Path $project 'tests\Rc55FeedbackTest.java'),(Join-Path $project 'tests\ArabicCliticsTest.java'),(Join-Path $project 'tests\TelexTest.java'),(Join-Path $project 'tests\ThaiTextTest.java'),(Join-Path $project 'tests\LanguageMenuTest.java'),(Join-Path $project 'tests\OriginGroupsTest.java'),(Join-Path $project 'tests\SecondBatchLanguagesTest.java'),(Join-Path $project 'tests\HangulInputTest.java'),(Join-Path $project 'tests\KeyWidthsTest.java'),(Join-Path $project 'tests\DetailLanguageTest.java')))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.LanguageEngineTest',(Join-Path $project 'tests\mes-candidates.tsv'),(Join-Path $project 'tests\hola-candidates.tsv'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.TesterUpgradeTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.KeyTouchGeometryTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.KeyboardFeaturesTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.TypoAndLanguageTest',(Join-Path $project 'tests\fixtures\common-words.tsv.gz'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.WordLearnerTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.DirectTranslationsTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.MeaningTextTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.NewLanguagesTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.FoldVectorsTest',(Join-Path $project 'docs\fold-vectors.json'))

Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.ArabicCliticsTest',(Join-Path $project 'docs\arabic-clitic-vectors.json'))

Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.TelexTest',(Join-Path $project 'docs\telex-vectors.json'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.ThaiTextTest',(Join-Path $project 'docs\thai-word-vectors.json'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.LanguageMenuTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.DetailLanguageTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.OriginGroupsTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.SecondBatchLanguagesTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.KeyWidthsTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.HangulInputTest',(Join-Path $project 'docs\hangul-vectors.json'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.ChineseInputTest',(Join-Path $project 'tests\fixtures\zh-readings.tsv'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.SensitiveTermsTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.OriginOrderTest',(Join-Path $project 'tests\fixtures\en-origins-v6.tsv'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc41FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc42FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.DevanagariTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc43FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc44FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc45FeedbackTest',(Join-Path $project 'docs\word-erase-vectors.json'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc46FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc49FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc54FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.Rc55FeedbackTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.UpdateButtonTest',$project)
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.WordTranslationFixesTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.FormLemmaOrderTest',(Join-Path $project 'docs\form-lemma-order-vectors.json'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.JapaneseInputTest',(Join-Path $project 'tests\fixtures\ja-readings-v6.tsv'))
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.OriginEditionsTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.TutorialTimelineTest',(Join-Path $project 'tests\fixtures\tutorial-timeline.json'))
$packagedAssets=Join-Path $build 'packaged-assets'
New-Item -ItemType Directory -Force -Path $packagedAssets | Out-Null
foreach($obsolete in @('ios-bundled-dictionary.json','ios-starter-vocabulary.json','common-dictionary.sqlite.gz')){
    $legacyAsset=Join-Path $packagedAssets $obsolete
    if(Test-Path -LiteralPath $legacyAsset){Remove-Item -LiteralPath $legacyAsset}
}
Get-ChildItem -LiteralPath (Join-Path $project 'assets') | Where-Object { $_.Name -notlike 'lexicon-*' } | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $packagedAssets -Recurse -Force }
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.LanguagePackInputTest')
Run-Checked $java @('-cp',(Join-Path $build 'tests'),'com.emili.adaptivekeyboard.PackDownloadTest',$build)
# This core-test build has no Gradle flavors: use the preview StoreServices (no Play Billing) and a BuildConfig
# with an empty phrase host, which keeps cloud translation off, as in a Gradle build without AMK_PHRASE_TRANSLATION_HOST.
$generated = Join-Path $build 'generated-core\com\emili\adaptivekeyboard'
New-Item -ItemType Directory -Force -Path $generated | Out-Null
Set-Content -LiteralPath (Join-Path $generated 'BuildConfig.java') -Encoding ascii -Value "package com.emili.adaptivekeyboard;`npublic final class BuildConfig { public static final String AMK_PHRASE_HOST = `"`"; public static final long AMK_CLOUD_PROJECT_NUMBER = 0L; }"
$sourceFiles = @(Get-ChildItem -LiteralPath (Join-Path $project 'src'),(Join-Path $project 'android\preview\java') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }) + (Join-Path $generated 'BuildConfig.java')
Run-Checked $javac (@('-encoding','UTF-8','--release','8','-classpath',$androidJar,'-d',(Join-Path $build 'classes')) + $sourceFiles)
Run-Checked (Join-Path $Jdk 'bin\jar.exe') @('cf',(Join-Path $build 'classes.jar'),'-C',(Join-Path $build 'classes'),'.')
Run-Checked (Join-Path $bt 'd8.bat') @('--lib',$androidJar,'--min-api','26','--output',(Join-Path $build 'dex'),(Join-Path $build 'classes.jar'))
Run-Checked (Join-Path $bt 'aapt2.exe') @('compile','--dir',(Join-Path $project 'res'),'-o',(Join-Path $build 'resources.zip'))
Run-Checked (Join-Path $bt 'aapt2.exe') @('link','-o',(Join-Path $build 'unsigned.apk'),'-I',$androidJar,'--manifest',$manifest,'-A',$packagedAssets,(Join-Path $build 'resources.zip'))
Add-Type -AssemblyName System.IO.Compression,System.IO.Compression.FileSystem
$apkZip = [System.IO.Compression.ZipFile]::Open((Join-Path $build 'unsigned.apk'),[System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apkZip,(Join-Path $build 'dex\classes.dex'),'classes.dex') | Out-Null
    # Windows aapt2 can emit backslashes for nested assets; Android requires '/'.
    foreach ($entry in @($apkZip.Entries | Where-Object { $_.FullName.Contains('\') })) {
        $canonicalName = $entry.FullName.Replace('\','/')
        if ($apkZip.GetEntry($canonicalName)) { throw "Duplicate APK path: $canonicalName" }
        $buffer = [System.IO.MemoryStream]::new()
        $input = $entry.Open()
        try { $input.CopyTo($buffer) } finally { $input.Dispose() }
        $canonical = $apkZip.CreateEntry($canonicalName)
        $output = $canonical.Open()
        try { $buffer.Position=0; $buffer.CopyTo($output) } finally { $output.Dispose(); $buffer.Dispose() }
        $entry.Delete()
    }
} finally { $apkZip.Dispose() }
Run-Checked (Join-Path $bt 'zipalign.exe') @('-f','-p','4',(Join-Path $build 'unsigned.apk'),(Join-Path $build 'aligned.apk'))
$keystore = Join-Path $build 'alpha.keystore'
if (-not (Test-Path -LiteralPath $keystore)) {
    Run-Checked (Join-Path $Jdk 'bin\keytool.exe') @('-genkeypair','-keystore',$keystore,'-storepass','android','-keypass','android','-alias','alpha','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=Adaptive Keyboard Alpha')
}
Run-Checked (Join-Path $bt 'apksigner.bat') @('sign','--ks',$keystore,'--ks-pass','pass:android','--key-pass','pass:android','--out',(Join-Path $build $apkName),(Join-Path $build 'aligned.apk'))
Run-Checked (Join-Path $bt 'apksigner.bat') @('verify','--verbose',(Join-Path $build $apkName))
& (Join-Path $PSScriptRoot 'verify-apk.ps1') -Apk (Join-Path $build $apkName)
Write-Output ('APK: ' + (Join-Path $build $apkName))
