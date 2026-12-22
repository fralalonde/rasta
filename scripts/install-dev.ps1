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
$java = if ($env:JAVA) { $env:JAVA } else { 'java' }
if (-not (Get-Command $java -ErrorAction SilentlyContinue)) {
    throw "Java was not found on PATH. Install JDK 25 or newer and make sure java is on PATH."
}
$javaVersionOutput = (& $java -version 2>&1 | Out-String)
if ($javaVersionOutput -notmatch 'version "(?<version>[^"]+)"') {
    throw "Could not determine the Java version from '$java -version'. Install JDK 25 or newer on PATH."
}
$javaVersion = $Matches['version']
$javaMajor = if ($javaVersion -match '^1\.(?<major>[0-9]+)') { $Matches['major'] } else { ($javaVersion -replace '^([0-9]+).*$', '$1') }
if ($javaMajor -notmatch '^[0-9]+$' -or [int]$javaMajor -lt 25) {
    throw "JDK 25 or newer is required on PATH (found Java $javaVersion at $java)."
}
$rastaJar = Join-Path $root 'rasta-cli\target\rasta.jar'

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
    if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
        throw 'Maven (mvn) was not found on PATH. Install Maven 3.9 or newer and make sure mvn is on PATH.'
    }
    & mvn -B -ntp -DskipTests package dependency:build-classpath '-DincludeScope=runtime' '-Dmdep.outputFile=target/runtime-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }
    Write-Host 'Building native Rasta for local development...'
    & $java '--enable-native-access=ALL-UNNAMED' '--sun-misc-unsafe-memory-access=allow' '-jar' $rastaJar (Join-Path (Join-Path $root 'scripts') 'build_native.rasta') '--skip-maven'
    if ($LASTEXITCODE -ne 0) { throw 'build_native.rasta failed' }
} elseif (-not (Test-Path -LiteralPath $rastaJar)) {
    throw 'missing rasta-cli/target/rasta.jar; run without -SkipBuild'
}

$tmp = Join-Path ([IO.Path]::GetTempPath()) ("rasta-dev-" + [guid]::NewGuid())
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
try {
    Write-Host "Packaging local development release $devVersion..."
    & $java '--enable-native-access=ALL-UNNAMED' '--sun-misc-unsafe-memory-access=allow' '-jar' $rastaJar (Join-Path (Join-Path $root 'scripts') 'package_dist.rasta') $devVersion $tmp
    if ($LASTEXITCODE -ne 0) { throw 'package_dist.rasta failed' }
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
