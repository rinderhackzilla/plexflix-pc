<#
.SYNOPSIS
    Nicht-invasive ADB-Hardwareinventur für die 3 PLEX CINEMA Fire-TV-Testgeräte.
.DESCRIPTION
    Liest ausschließlich System-, Display- und Audio-Eigenschaften (getprop, wm, meminfo, dumpsys)
    von FIRETV_4K_01, FIRETV_4K_02 und FIRETV_4K_MAX aus und schreibt Markdown- und JSON-Berichte
    nach docs/testing/inventory/. Nimmt KEINE Änderungen auf den Geräten vor.
#>
[CmdletBinding()]
param(
    [string]$FireTv4k01Ip,
    [string]$FireTv4k02Ip,
    [string]$FireTv4kMaxIp,
    [int]$AdbPort = 5555
)

$ErrorActionPreference = "Stop"

function Resolve-AdbPath {
    $cmd = Get-Command "adb" -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb.exe nicht gefunden. Erwartet im PATH oder unter: $sdkAdb"
}

function Resolve-DeviceGeneration([string]$model) {
    switch ($model.Trim()) {
        "AFTMM"  { return "Fire TV Stick 4K (1st Gen, 2018)" }
        "AFTKM"  { return "Fire TV Stick 4K (2nd Gen, 2023)" }
        "AFTKA"  { return "Fire TV Stick 4K Max (1st Gen, 2021)" }
        "AFTKRT" { return "Fire TV Stick 4K Max (2nd Gen, 2023)" }
        default  { return "Unbekanntes/Neueres Modell ($model) - manuell gegen Amazon Device Specs prüfen" }
    }
}

function Invoke-AdbShell([string]$adb, [string]$target, [string]$shellCmd) {
    $out = & $adb -s $target shell $shellCmd 2>&1
    if ($LASTEXITCODE -ne 0) {
        return "ERROR: $($out -join ' ')"
    }
    return ($out -join "`n").Trim()
}

$adb = Resolve-AdbPath
Write-Host "Verwende ADB: $adb" -ForegroundColor Cyan

if (-not $PSBoundParameters.ContainsKey("FireTv4k01Ip") -and
    -not $PSBoundParameters.ContainsKey("FireTv4k02Ip") -and
    -not $PSBoundParameters.ContainsKey("FireTv4kMaxIp")) {
    $FireTv4k01Ip  = Read-Host "IP-Adresse für FIRETV_4K_01 (Enter zum Überspringen)"
    $FireTv4k02Ip  = Read-Host "IP-Adresse für FIRETV_4K_02 (Enter zum Überspringen)"
    $FireTv4kMaxIp = Read-Host "IP-Adresse für FIRETV_4K_MAX (Enter zum Überspringen)"
}

$targets = @(
    @{ Alias = "FIRETV_4K_01";  Role = "Fire TV Stick 4K (TV-Lautsprecher)";                        Ip = $FireTv4k01Ip },
    @{ Alias = "FIRETV_4K_02";  Role = "Fire TV Stick 4K (TV-Lautsprecher)";                        Ip = $FireTv4k02Ip },
    @{ Alias = "FIRETV_4K_MAX"; Role = "Fire TV Stick 4K Max (Amazon Home Theater 2x Echo Studio)"; Ip = $FireTv4kMaxIp }
)

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$outDir = Join-Path $repoRoot "docs\testing\inventory"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$summaryRows = @()

foreach ($item in $targets) {
    $alias = $item.Alias
    $ip = ($item.Ip | Out-String).Trim()
    if ([string]::IsNullOrWhiteSpace($ip)) {
        Write-Host "[$alias] Übersprungen (keine IP angegeben)." -ForegroundColor Yellow
        $summaryRows += "| $alias | - | Übersprungen | - | - | - | - |"
        continue
    }

    $endpoint = "${ip}:${AdbPort}"
    Write-Host "[$alias] Verbinde mit $endpoint (nur lesend)..." -ForegroundColor Green
    $connectOut = & $adb connect $endpoint 2>&1
    Write-Host "  $($connectOut -join ' ')"

    $state = (& $adb -s $endpoint get-state 2>&1 | Out-String).Trim()
    if ($state -ne "device") {
        Write-Warning "[$alias] Gerät nicht im Zustand 'device' (aktuell: '$state'). Bitte RSA-Prompt am TV bestätigen!"
        $summaryRows += "| $alias | $endpoint | Fehler ($state) | - | - | - | - |"
        continue
    }

    $model       = Invoke-AdbShell $adb $endpoint "getprop ro.product.model"
    $device      = Invoke-AdbShell $adb $endpoint "getprop ro.product.device"
    $manufacturer= Invoke-AdbShell $adb $endpoint "getprop ro.product.manufacturer"
    $hardware    = Invoke-AdbShell $adb $endpoint "getprop ro.hardware"
    $abi         = Invoke-AdbShell $adb $endpoint "getprop ro.product.cpu.abi"
    $fireOsName  = Invoke-AdbShell $adb $endpoint "getprop ro.build.version.name"
    $androidRel  = Invoke-AdbShell $adb $endpoint "getprop ro.build.version.release"
    $sdk         = Invoke-AdbShell $adb $endpoint "getprop ro.build.version.sdk"
    $buildId     = Invoke-AdbShell $adb $endpoint "getprop ro.build.display.id"
    $fingerprint = Invoke-AdbShell $adb $endpoint "getprop ro.build.fingerprint"
    $wmSize      = Invoke-AdbShell $adb $endpoint "wm size"
    $wmDensity   = Invoke-AdbShell $adb $endpoint "wm density"
    $memTotal    = Invoke-AdbShell $adb $endpoint "grep MemTotal /proc/meminfo"

    $displayRaw  = Invoke-AdbShell $adb $endpoint "dumpsys display"
    $displayLines = ($displayRaw -split "`n" | Where-Object { $_ -match "hdr|dolby|dv|supportedModes|activeMode|HdrCapabilities|DisplayModeRecord" }) -join "`n"

    $audioRaw    = Invoke-AdbShell $adb $endpoint "dumpsys media.audio_flinger"
    $audioLines  = ($audioRaw -split "`n" | Where-Object { $_ -match "encoding|AC3|E_AC3|JOC|TRUEHD|DTS|channel|sampleRate|format" }) -join "`n"

    $generation  = Resolve-DeviceGeneration $model
    $timestamp   = (Get-Date).ToString("yyyy-MM-dd HH:mm:ss zzz")

    $record = [ordered]@{
        alias         = $alias
        role          = $item.Role
        endpoint      = $endpoint
        capturedAt    = $timestamp
        model         = $model
        generation    = $generation
        device        = $device
        manufacturer  = $manufacturer
        hardware      = $hardware
        abi           = $abi
        fireOsVersion = $fireOsName
        androidRelease= $androidRel
        androidSdk    = $sdk
        buildNumber   = $buildId
        fingerprint   = $fingerprint
        wmSize        = $wmSize
        wmDensity     = $wmDensity
        memTotal      = $memTotal
        displayHdrInfo= $displayLines
        audioFlinger  = $audioLines
    }

    $jsonPath = Join-Path $outDir "$alias.json"
    $record | ConvertTo-Json -Depth 4 | Set-Content -Path $jsonPath -Encoding UTF8

    $md = @"
# Hardwareinventur: $alias

- **Erfasst am:** $timestamp
- **Rolle:** $($item.Role)
- **ADB-Endpunkt:** ``$endpoint``
- **Modell (`ro.product.model`):** ``$model``
- **Erkannte Generation:** $generation
- **Geräte-Codename (`ro.product.device`):** ``$device``
- **Hardware / ABI:** ``$hardware`` / ``$abi``
- **Fire OS (`ro.build.version.name`):** ``$fireOsName``
- **Android-Version / API-Level:** Android ``$androidRel`` (SDK ``$sdk``)
- **Build-Nummer (`ro.build.display.id`):** ``$buildId``
- **Fingerprint:** ``$fingerprint``
- **Auflösung / Dichte:** ``$wmSize`` | ``$wmDensity``
- **Arbeitsspeicher:** ``$memTotal``

## Display / HDR Capabilities (`dumpsys display` Auszug)

``````text
$displayLines
``````

## Audio Capabilities (`dumpsys media.audio_flinger` Auszug)

``````text
$audioLines
``````
"@
    $mdPath = Join-Path $outDir "$alias.md"
    Set-Content -Path $mdPath -Encoding UTF8 -Value $md

    $summaryRows += "| $alias | ``$model`` | $generation | ``$fireOsName`` | Android $androidRel (API $sdk) | ``$wmSize`` | [Report]($alias.md) |"
    Write-Host "[$alias] Gespeichert nach $mdPath" -ForegroundColor Cyan
}

$summaryMd = @"
# ADB-Inventur Zusammenfassung

**Stand:** $((Get-Date).ToString("yyyy-MM-dd HH:mm:ss zzz"))

| Alias | Modell | Generation | Fire OS | Android / SDK | Auflösung | Details |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
$($summaryRows -join "`n")
"@
Set-Content -Path (Join-Path $outDir "INVENTORY_SUMMARY.md") -Encoding UTF8 -Value $summaryMd
Write-Host "`nInventur abgeschlossen. Zusammenfassung: $(Join-Path $outDir 'INVENTORY_SUMMARY.md')" -ForegroundColor Green
