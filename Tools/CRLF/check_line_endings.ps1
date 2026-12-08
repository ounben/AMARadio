<#
.SYNOPSIS
    Prueft alle Git-Dateien im Repository auf Zeilenenden (LF vs. CRLF/CR)
    und kann CRLF/CR optional mit -Fix auf LF umwandeln.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File Tools\check_line_endings.ps1
    powershell -ExecutionPolicy Bypass -File Tools\check_line_endings.ps1 -Fix
    powershell -ExecutionPolicy Bypass -File Tools\check_line_endings.ps1 -IncludeBat
#>
[CmdletBinding()]
param(
    [switch]$Fix,
    [switch]$IncludeBat,
    [switch]$TrackedOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = (& git rev-parse --show-toplevel 2>$null)
if (-not $repoRoot) {
    $repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
}
$repoRoot = [System.IO.Path]::GetFullPath($repoRoot)

$binaryExtensions = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
@(
    '.png', '.jpg', '.jpeg', '.gif', '.webp', '.ico', '.bmp', '.avif',
    '.db', '.sqlite', '.sqlite3', '.gz', '.zip', '.7z', '.tar', '.xz',
    '.jar', '.aar', '.apk', '.aab', '.dex', '.class', '.so', '.dll', '.exe',
    '.jks', '.keystore', '.p12', '.bin', '.dat', '.pdf',
    '.ttf', '.otf', '.woff', '.woff2',
    '.mp3', '.ogg', '.aac', '.m4a', '.wav', '.flac', '.mp4', '.mkv'
) | ForEach-Object { [void]$binaryExtensions.Add($_) }

$gitArgs = if ($TrackedOnly) {
    @('-c', 'core.quotepath=false', '-C', $repoRoot, 'ls-files')
} else {
    @('-c', 'core.quotepath=false', '-C', $repoRoot, 'ls-files', '--cached', '--others', '--exclude-standard')
}

$files = & git @gitArgs | Where-Object { $_ -ne '' } | Sort-Object -Unique
if ($LASTEXITCODE -ne 0) {
    Write-Error "git ls-files fehlgeschlagen (Exit-Code $LASTEXITCODE)."
    exit 2
}

# ISO-8859-1 bildet Bytes 0x00..0xFF 1:1 verlustfrei auf Chars ab (kein UTF-8-BOM, keine Zeichensatz-Aenderung)
$latin1 = [System.Text.Encoding]::GetEncoding(28591)

$checkedCount = 0
$skippedBinary = 0
$skippedBat = 0
$issues = [System.Collections.Generic.List[pscustomobject]]::new()

foreach ($relPath in $files) {
    $fullPath = Join-Path $repoRoot $relPath
    if (-not (Test-Path -LiteralPath $fullPath -PathType Leaf)) {
        continue
    }

    $ext = [System.IO.Path]::GetExtension($relPath)
    if ($binaryExtensions.Contains($ext)) {
        $skippedBinary++
        continue
    }

    if (-not $IncludeBat -and ($ext -ieq '.bat' -or $ext -ieq '.cmd')) {
        $skippedBat++
        continue
    }

    $bytes = [System.IO.File]::ReadAllBytes($fullPath)
    if ($bytes.Length -eq 0) {
        $checkedCount++
        continue
    }

    # Null-Byte-Check fuer sonstige Binaerdateien (nativer .NET-Scan)
    if ([System.Array]::IndexOf($bytes, [byte]0) -ge 0) {
        $skippedBinary++
        continue
    }

    $checkedCount++

    # Schnellpfad: Kein CR-Byte (0x0D) enthalten => garantiert reines LF (oder Einzeiler)
    if ([System.Array]::IndexOf($bytes, [byte]13) -lt 0) {
        continue
    }

    # Nur Dateien mit CR/CRLF genau analysieren
    $raw = $latin1.GetString($bytes)
    $crlfCount = [regex]::Matches($raw, "`r`n").Count
    $totalCr = [regex]::Matches($raw, "`r").Count
    $totalLf = [regex]::Matches($raw, "`n").Count
    $crOnlyCount = $totalCr - $crlfCount
    $lfOnlyCount = $totalLf - $crlfCount

    $kind = if ($crlfCount -gt 0 -and $lfOnlyCount -eq 0 -and $crOnlyCount -eq 0) {
        'CRLF'
    } elseif ($crOnlyCount -gt 0 -and $crlfCount -eq 0 -and $lfOnlyCount -eq 0) {
        'CR'
    } else {
        'MIXED'
    }

    $fixed = $false
    if ($Fix) {
        $normalized = $raw.Replace("`r`n", "`n").Replace("`r", "`n")
        [System.IO.File]::WriteAllBytes($fullPath, $latin1.GetBytes($normalized))
        $fixed = $true
    }

    $issues.Add([pscustomobject]@{
        Path  = $relPath
        Type  = $kind
        CRLF  = $crlfCount
        LF    = $lfOnlyCount
        CR    = $crOnlyCount
        Fixed = $fixed
    })
}

Write-Host "Repository: $repoRoot"
Write-Host "Gepruefte Textdateien: $checkedCount (Binaer uebersprungen: $skippedBinary, .bat/.cmd uebersprungen: $skippedBat)"

if ($issues.Count -eq 0) {
    Write-Host "OK: Alle geprueften Textdateien verwenden ausschliesslich LF." -ForegroundColor Green
    exit 0
}

Write-Host ""
if ($Fix) {
    Write-Host "Konvertierte Dateien auf LF: $($issues.Count)" -ForegroundColor Yellow
} else {
    Write-Host "Dateien mit CRLF/CR gefunden: $($issues.Count)" -ForegroundColor Red
}

$issues | Format-Table -AutoSize Path, Type, CRLF, LF, CR, Fixed

if (-not $Fix) {
    Write-Host "Hinweis: Mit '-Fix' werden alle aufgelisteten Dateien automatisch auf LF umgewandelt."
    exit 1
}
exit 0
