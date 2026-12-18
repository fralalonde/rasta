[CmdletBinding()]
param(
    [string]$Version = $env:RASTA_VERSION,
    [switch]$Yes,
    [switch]$NoModifyShell,
    [switch]$NoActivate,
    [string]$Archive = $env:RASTA_ARCHIVE,
    [string]$DownloadBaseUrl = $env:RASTA_DOWNLOAD_BASE_URL
)
$ErrorActionPreference = 'Stop'

# PowerShell release installer for Windows (also works with pwsh on other
# platforms for testing). Each version is installed into its own directory
# below the rasta tool home (default %USERPROFILE%\.rsdk\tools\rasta) so
# multiple versions live side by side and rsdk sees Rasta as a toolchain.
$repository = if ($env:RASTA_REPOSITORY) { $env:RASTA_REPOSITORY } else { 'fralalonde/rasta' }
$rsdkHome = if ($env:RSDK_HOME) { $env:RSDK_HOME } else { Join-Path $HOME '.rsdk' }
$rastaHome = if ($env:RASTA_HOME) { $env:RASTA_HOME } else { Join-Path (Join-Path $rsdkHome 'tools') 'rasta' }

$isWindowsHost = ($env:OS -eq 'Windows_NT') -or ($PSVersionTable.PSEdition -eq 'Desktop')
if ($isWindowsHost) {
    $osName = 'windows'
} elseif ($IsMacOS) {
    $osName = 'macos'
} elseif ($IsLinux) {
    $osName = 'linux'
} else {
    $osName = 'windows'
}
$archRaw = if ($env:PROCESSOR_ARCHITECTURE) {
    $env:PROCESSOR_ARCHITECTURE
} else {
    [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture.ToString()
}
$arch = switch ($archRaw.ToUpperInvariant()) {
    'AMD64' { 'x86_64' }
    'X86_64' { 'x86_64' }
    'ARM64' { 'arm64' }
    'AARCH64' { 'arm64' }
    default { throw "Unsupported architecture: $archRaw" }
}
$platform = "$osName-$arch"
$exeSuffix = if ($osName -eq 'windows') { '.exe' } else { '' }

if (-not $Version) {
    if ($Archive) { throw '--archive requires -Version (or RASTA_VERSION).' }
    $latest = Invoke-RestMethod -Uri "https://api.github.com/repos/$repository/releases/latest"
    $Version = $latest.tag_name
}
if (-not $Version) { throw 'Unable to determine the latest Rasta version; pass -Version VERSION.' }
if ($Version -match '^v') {
    $tag = $Version
} elseif ($Version -match '^[0-9]') {
    $tag = "v$Version"
} else {
    $tag = $Version
}
$safeTag = $tag -replace '[/+]', '-'
$asset = "rasta-$safeTag-$platform.zip"
$archiveRoot = "rasta-$safeTag-$platform"

function Remove-RastaEntry {
    param([string]$Path)
    $item = Get-Item -LiteralPath $Path -Force -ErrorAction SilentlyContinue
    if ($null -eq $item) { return }
    if (($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
        & cmd /c rmdir "$Path" 2>$null | Out-Null
        if (Test-Path -LiteralPath $Path) {
            Remove-Item -LiteralPath $Path -Force -ErrorAction SilentlyContinue
        }
    } else {
        Remove-Item -LiteralPath $Path -Recurse -Force
    }
}

function Set-RastaLink {
    param([string]$Link, [string]$Target)
    $parent = Split-Path -Parent $Link
    if ($parent) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
    Remove-RastaEntry $Link
    try {
        New-Item -ItemType SymbolicLink -Path $Link -Target $Target -Force | Out-Null
    } catch {
        New-Item -ItemType Junction -Path $Link -Target $Target -Force | Out-Null
    }
}

function Get-RastaFile {
    param([string]$Uri, [string]$OutFile)
    if ($Uri -match '^file://') {
        $local = ([System.Uri]$Uri).LocalPath
        Copy-Item -LiteralPath $local -Destination $OutFile -Force
    } else {
        Invoke-WebRequest -UseBasicParsing -Uri $Uri -OutFile $OutFile
    }
}

$tmp = Join-Path ([IO.Path]::GetTempPath()) ("rasta-install-" + [guid]::NewGuid())
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
try {
    $archiveFile = $Archive
    if ($archiveFile) {
        if (-not (Test-Path -LiteralPath $archiveFile)) { throw "Archive not found: $archiveFile" }
        $archiveFile = (Resolve-Path -LiteralPath $archiveFile).Path
    } else {
        $base = if ($DownloadBaseUrl) { $DownloadBaseUrl.TrimEnd('/') } else {
            "https://github.com/$repository/releases/download/$tag"
        }
        $archiveFile = Join-Path $tmp $asset
        Get-RastaFile -Uri "$base/$asset" -OutFile $archiveFile
        $sumsFile = Join-Path $tmp 'SHA256SUMS'
        $haveSums = $false
        try {
            Get-RastaFile -Uri "$base/SHA256SUMS" -OutFile $sumsFile
            $haveSums = $true
        } catch {
            $haveSums = $false
        }
        if ($haveSums) {
            $expected = $null
            foreach ($line in Get-Content -LiteralPath $sumsFile) {
                if ($line -match '^([0-9A-Fa-f]{64})\s+\*?(.+)$' -and $Matches[2] -eq $asset) {
                    $expected = $Matches[1].ToLowerInvariant()
                    break
                }
            }
            if ($expected) {
                $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $archiveFile).Hash.ToLowerInvariant()
                if ($actual -ne $expected) {
                    throw "Checksum mismatch for $asset (expected $expected, got $actual)."
                }
            } else {
                Write-Warning "No checksum entry for $asset in SHA256SUMS."
            }
        }
    }

    $unpack = Join-Path $tmp 'unpack'
    Expand-Archive -Path $archiveFile -DestinationPath $unpack -Force
    $extracted = Join-Path $unpack $archiveRoot
    if (-not (Test-Path -LiteralPath $extracted)) {
        throw "Release archive is missing $archiveRoot"
    }
    foreach ($required in @("bin/jah$exeSuffix", "bin/rastac$exeSuffix", "bin/rasta-lsp$exeSuffix", 'VERSION')) {
        $requiredPath = Join-Path $extracted $required
        if (-not (Test-Path -LiteralPath $requiredPath)) {
            throw "Release archive is missing $archiveRoot/$required"
        }
    }

    New-Item -ItemType Directory -Force -Path $rastaHome | Out-Null
    $target = Join-Path $rastaHome $tag
    # Reinstalling an existing version replaces its files; other versions stay.
    Remove-RastaEntry $target
    Move-Item -LiteralPath $extracted -Destination $target

    if (-not $NoActivate) {
        Set-RastaLink (Join-Path $rastaHome 'current') $target
    }
    $currentLink = Join-Path $rastaHome 'current'
    $currentItem = Get-Item -LiteralPath $currentLink -Force -ErrorAction SilentlyContinue
    if ($null -eq $currentItem) {
        Set-RastaLink $currentLink $target
    }
    $defaultLink = Join-Path $rastaHome 'default'
    $defaultItem = Get-Item -LiteralPath $defaultLink -Force -ErrorAction SilentlyContinue
    if ($null -eq $defaultItem) {
        Set-RastaLink $defaultLink $target
    }

    $currentBin = Join-Path (Join-Path $rastaHome 'current') 'bin'
    Write-Host "Installed Rasta $tag to $target"

    # Make the tool available in this PowerShell session immediately.
    if (($env:Path -split [IO.Path]::PathSeparator) -notcontains $currentBin) {
        $env:Path = $currentBin + [IO.Path]::PathSeparator + $env:Path
    }

    $modify = $false
    if (-not $NoModifyShell) {
        if ($Yes) {
            $modify = $true
        } else {
            $answer = Read-Host "Configure Rasta PATH in $PROFILE now? [Y/n]"
            $modify = ($answer -eq '') -or ($answer -match '^(?i:y|yes)$')
        }
    }
    if ($modify) {
        $profilePath = $PROFILE
        $profileDir = Split-Path -Parent $profilePath
        if ($profileDir) { New-Item -ItemType Directory -Force -Path $profileDir | Out-Null }
        if (-not (Test-Path -LiteralPath $profilePath)) {
            New-Item -ItemType File -Path $profilePath -Force | Out-Null
        }
        $start = '# >>> rasta initialize >>>'
        $end = '# <<< rasta initialize <<<'
        $profileText = Get-Content -LiteralPath $profilePath -Raw -ErrorAction SilentlyContinue
        if ($profileText -and $profileText.Contains($start)) {
            Write-Host "Rasta initialization already present in $profilePath; not modified."
        } else {
            $quoted = $currentBin.Replace("'", "''")
            $block = "`n$start`nif ((`$env:Path -split [IO.Path]::PathSeparator) -notcontains '$quoted') { `$env:Path = '$quoted' + [IO.Path]::PathSeparator + `$env:Path }`n$end"
            Add-Content -LiteralPath $profilePath -Value $block
            Write-Host "Configured PowerShell via $profilePath."
        }
        Write-Host "Open a new PowerShell window, or run: `$env:Path = '$currentBin;' + `$env:Path"
    } else {
        Write-Host 'Shell configuration not modified. Activate Rasta with:'
        Write-Host "  `$env:Path = '$currentBin;' + `$env:Path"
    }
} finally {
    if (Test-Path -LiteralPath $tmp) {
        Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
    }
}
