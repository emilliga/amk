# Runs tests/guardrails_test.py with the first working Python on this PC.
# Usage: powershell -ExecutionPolicy Bypass -File scripts/guardrails.ps1
# Exit code: 0 when every guardrail passes; 1 on a guardrail failure; 2 when no Python is found.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$candidates = @(
    $env:AMK_PYTHON,
    (Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Python\Python313\python.exe'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Python\Python312\python.exe')
)
foreach ($name in 'py', 'python', 'python3') {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    # Skip the Windows Store stub in WindowsApps, which only opens the Store.
    if ($cmd -and $cmd.Source -notmatch 'WindowsApps') { $candidates += $cmd.Source }
}
$python = $null
foreach ($c in $candidates) {
    if (-not $c -or -not (Test-Path $c)) { continue }
    try { & $c -c 'import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)' 2>$null } catch { continue }
    if ($LASTEXITCODE -eq 0) { $python = $c; break }
}
if (-not $python) {
    Write-Output 'No Python 3.8+ found. Install it (winget install Python.Python.3.12) or set AMK_PYTHON to python.exe.'
    exit 2
}
Write-Output "Python: $python"
& $python (Join-Path $root 'tests\guardrails_test.py')
exit $LASTEXITCODE
