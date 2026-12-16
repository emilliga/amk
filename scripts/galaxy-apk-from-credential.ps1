<#
Builds the Galaxy Store APK (the "galaxy" flavor: no Google Play libraries) and signs it with the Play upload key
(owner, 15 Dec 2026: "Reuse upload key"), whose password is saved in Windows Credential Manager (generic credential
"AMK/upload.pwd", as for scripts/play-bundle-from-credential.ps1). The password is read
in memory only: never printed, written to disk or passed on the command line. Owner, 15 Dec 2026: "let's publish in
galaxy store". Run it in a normal PowerShell window:

    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\galaxy-apk-from-credential.ps1
#>
param(
    [string]$StoreTarget = 'AMK/upload.pwd',
    [string]$KeyStore = 'C:\Users\emili\Documents\Codex\AMK-private-signing\upload.jks',
    [string]$KeyAlias = 'amk-upload'
)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
Set-Location $project
Add-Type -Namespace AmkCred -Name Native -MemberDefinition @'
[StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
public struct CREDENTIAL {
    public int Flags; public int Type; public string TargetName; public string Comment;
    public System.Runtime.InteropServices.ComTypes.FILETIME LastWritten;
    public int CredentialBlobSize; public IntPtr CredentialBlob; public int Persist;
    public int AttributeCount; public IntPtr Attributes; public string TargetAlias; public string UserName;
}
[DllImport("advapi32.dll", EntryPoint = "CredReadW", CharSet = CharSet.Unicode, SetLastError = true)]
public static extern bool CredRead(string target, int type, int flags, out IntPtr credential);
[DllImport("advapi32.dll")] public static extern void CredFree(IntPtr buffer);
// The saved bytes may be UTF-16 (cmdkey, the Windows UI) or UTF-8 (some scripts); return both readings.
public static string[] Secrets(string target) {
    IntPtr p;
    if (!CredRead(target, 1, 0, out p)) return null;
    try {
        CREDENTIAL c = (CREDENTIAL)Marshal.PtrToStructure(p, typeof(CREDENTIAL));
        byte[] b = new byte[c.CredentialBlobSize];
        if (b.Length > 0) Marshal.Copy(c.CredentialBlob, b, 0, b.Length);
        string utf16 = System.Text.Encoding.Unicode.GetString(b).TrimEnd('\0');
        string utf8 = System.Text.Encoding.UTF8.GetString(b).TrimEnd('\0');
        return new string[] { utf16, utf8, utf16.Trim(), utf8.Trim() };
    } finally { CredFree(p); }
}
'@
if (-not (Test-Path -LiteralPath $KeyStore -PathType Leaf)) { throw "Upload keystore not found: $KeyStore" }
$keytool = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot\bin\keytool.exe'
# Pick the reading of the saved password that opens the keystore. keytool's output is discarded, so the
# password is never shown; only whether it worked.
function Find-Password([string]$target) {
    # keytool reports a wrong password on stderr; PowerShell 5.1 would turn that into a stop under 'Stop'.
    $ErrorActionPreference = 'Continue'
    $candidates = [AmkCred.Native]::Secrets($target)
    if ($null -eq $candidates) { throw "No saved password found under the generic credential '$target'." }
    foreach ($candidate in ($candidates | Where-Object { $_ } | Select-Object -Unique)) {
        $env:AMK_PROBE = $candidate
        & $keytool -list -keystore $KeyStore -storepass:env AMK_PROBE *> $null
        $ok = ($LASTEXITCODE -eq 0)
        Remove-Item Env:AMK_PROBE -ErrorAction SilentlyContinue
        if ($ok) { return $candidate }
    }
    throw "The password saved under '$target' does not open $KeyStore."
}
$password = Find-Password $StoreTarget
Write-Output 'The saved password opens the upload keystore.'
$jdk = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$sdk = @(
    'C:\Users\emili\AppData\Local\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk',
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
) | Where-Object { Test-Path -LiteralPath (Join-Path $_ 'platforms') } | Select-Object -First 1
if (-not $sdk) { throw 'Android SDK not found.' }
Set-Content -LiteralPath (Join-Path $project 'local.properties') -Value ('sdk.dir=' + ($sdk -replace '\\', '/')) -Encoding ascii
$env:JAVA_HOME = $jdk; $env:ANDROID_HOME = $sdk
$buildTools = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory | Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } | Select-Object -Last 1
$env:AMK_GALAXY_PASSWORD = $password; $password = $null
try {
    & ./gradlew.bat assembleGalaxyRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Galaxy build failed.' }
    $unsigned = Join-Path $project 'build/outputs/apk/galaxy/release/AMK-galaxy-release-unsigned.apk'
    [xml]$manifest = Get-Content -LiteralPath 'AndroidManifest.xml'
    $version = $manifest.manifest.GetAttribute('versionName', 'http://schemas.android.com/apk/res/android')
    $aligned = Join-Path $project "build/AMK-$version-galaxy-aligned.apk"
    $result = Join-Path $project "build/AMK-$version-galaxy.apk"
    & (Join-Path $buildTools.FullName 'zipalign.exe') -f -p 4 $unsigned $aligned
    if ($LASTEXITCODE -ne 0) { throw 'zipalign failed.' }
    & (Join-Path $buildTools.FullName 'apksigner.bat') sign --ks $KeyStore --ks-key-alias $KeyAlias --ks-pass env:AMK_GALAXY_PASSWORD --key-pass env:AMK_GALAXY_PASSWORD --out $result $aligned
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed.' }
    Remove-Item -LiteralPath $aligned -Force
    & (Join-Path $buildTools.FullName 'apksigner.bat') verify --print-certs $result
    if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed.' }
    & (Join-Path $PSScriptRoot 'verify-apk.ps1') -Apk $result
    Get-FileHash -LiteralPath $result -Algorithm SHA256
    Write-Output "Galaxy Store APK: $result"
    Write-Output 'Done. Tell Claude the Galaxy APK is signed.'
} finally {
    Remove-Item Env:AMK_GALAXY_PASSWORD -ErrorAction SilentlyContinue
}
