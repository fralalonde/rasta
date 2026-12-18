[CmdletBinding()]
param(
    [switch]$SkipBuild,
    [switch]$NoActivate
)
$ErrorActionPreference = 'Stop'

# Build the working tree and deploy it as the dedicated `dev` version beside
# release installs. Run from the repository root:
#   ./scripts/install-dev.ps1
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$devVersion = if ($env:RASTA_DEV_VERSION) { $env:RASTA_DEV_VERSION } else { 'dev' }
$python = if ($env:PYTHON) { $env:PYTHON } else { 'python' }

$isWindowsHost = ($env:OS -eq 'Windows_NT') -or ($PSVersionTable.PSEdition -eq 'Desktop')
if ($isWindowsHost) { $osName = 'windows' } elseif ($IsMacOS) { $osName = 'macos' } elseif ($IsLinux) { $osName = 'linux' } else { $osName = 'windows' }
$archRaw = if ($env:PROCESSOR_ARCHITECTURE) { $env:PROCESSOR_ARCHITECTURE } else { [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture.ToString() }
$arch = switch ($archRaw.ToUpperInvariant()) {
    'AMD64' { 'x86_64' }
    'X86_64' { 'x86_64' }
    'ARM64' { 'arm64' }
    'AARCH64' { 'arm64' }
    default { throw "Unsupported architecture: $archRaw" }
}
$platform = "$osName-$arch"

if (-not $SkipBuild) {
    Write-Host 'Building native Rasta for local development...'
    & $python (Join-Path (Join-Path $root 'scripts') 'build_native.py')
    if ($LASTEXITCODE -ne 0) { throw 'build_native.py failed' }
}

$tmp = Join-Path ([IO.Path]::GetTempPath()) ("rasta-dev-" + [guid]::NewGuid())
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
try {
    Write-Host "Packaging local development release $devVersion..."
    & $python (Join-Path (Join-Path $root 'scripts') 'package_dist.py') $devVersion $tmp
    if ($LASTEXITCODE -ne 0) { throw 'package_dist.py failed' }
    $safeVersion = $devVersion -replace '[/+]', '-'
    $archive = Join-Path $tmp "rasta-$safeVersion-$platform.zip"
    if (-not (Test-Path -LiteralPath $archive)) { throw "Packaging did not produce $archive" }
    $installArgs = @('-Version', $devVersion, '-Archive', $archive, '-NoModifyShell')
    if ($NoActivate) { $installArgs += '-NoActivate' }
    & (Join-Path (Join-Path $root 'scripts') 'install.ps1') @installArgs
    if (-not $?) { throw 'install.ps1 failed' }
} finally {
    if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue }
}
