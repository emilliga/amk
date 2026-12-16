<#
Builds and upload-signs the Play bundle with the upload-key password saved in Windows Credential
Manager (generic credential "AMK/upload.pwd" by default). The password is read in memory only: it is
never printed, written to disk or passed on the command line, and it is removed from the environment
when the build ends. The same password is used for the store and the key unless -KeyTarget names a
second credential.

    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\play-bundle-from-credential.ps1
#>
param(
    [string]$StoreTarget = 'AMK/upload.pwd',
    [string]$KeyTarget = '',
    [string]$KeyStore = 'C:\Users\emili\Documents\Codex\AMK-private-signing\upload.jks'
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
$store = Find-Password $StoreTarget
$key = if ($KeyTarget) { Find-Password $KeyTarget } else { $store }
Write-Output 'The saved password opens the upload keystore.'
# The SDK was installed from inside the Claude desktop app, so Windows keeps it in that app's private
# LocalCache. A normal PowerShell window only sees it there; Claude's own tools see the plain AppData path.
$sdk = @(
    'C:\Users\emili\AppData\Local\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\Android\Sdk',
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
) | Where-Object { Test-Path -LiteralPath (Join-Path $_ 'platforms') } | Select-Object -First 1
if (-not $sdk) { throw 'Android SDK not found.' }
Set-Content -LiteralPath (Join-Path $project 'local.properties') -Value ('sdk.dir=' + ($sdk -replace '\\', '/')) -Encoding ascii
$env:AMK_PHRASE_TRANSLATION_HOST = 'amk-owl-beta-356122606661.europe-west1.run.app'
$env:AMK_CLOUD_PROJECT_NUMBER = '356122606661'
$env:AMK_STORE_PASSWORD = $store
$env:AMK_KEY_PASSWORD = $key
$store = $null; $key = $null
Write-Output "Password read from Credential Manager ('$StoreTarget'); building the Play bundle..."
try {
    & (Join-Path $PSScriptRoot 'build-play-bundle.ps1') -Sdk $sdk -Jdk 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot' -KeyStore $KeyStore
    Write-Output 'Done. Tell Claude the bundle is signed.'
} finally {
    Remove-Item Env:AMK_STORE_PASSWORD, Env:AMK_KEY_PASSWORD -ErrorAction SilentlyContinue
}
