<#
.SYNOPSIS
    Installiert die PLEX CINEMA Debug-APK per ADB auf einem der 3 Fire-TV-Geraete.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("FIRETV_4K_01", "FIRETV_4K_02", "FIRETV_4K_MAX", "CUSTOM")]
    [string]$TargetAlias,

    [Parameter(Mandatory = $true)]
    [string]$DeviceIp,

    [int]$AdbPort = 5555,
    [switch]$Launch
)

$ErrorActionPreference = "Stop"

function Resolve-AdbPath {
    $cmd = Get-Command "adb" -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb.exe nicht gefunden."
}

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$apk = Join-Path $repoRoot "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apk)) {
    throw "Debug-APK nicht gefunden: $apk. Bitte zuerst .\scripts\build-debug.ps1 ausfuehren."
}

$adb = Resolve-AdbPath
$endpoint = "${DeviceIp}:${AdbPort}"

Write-Host "[$TargetAlias] Verbinde mit $endpoint..." -ForegroundColor Cyan
& $adb connect $endpoint
$state = (& $adb -s $endpoint get-state 2>&1 | Out-String).Trim()
if ($state -ne "device") {
    throw "[$TargetAlias] Geraet nicht bereit (Status: $state). RSA-Prompt am TV pruefen."
}

Write-Host "[$TargetAlias] Installiere $apk..." -ForegroundColor Green
& $adb -s $endpoint install -r $apk
if ($LASTEXITCODE -ne 0) {
    throw "ADB-Installation fehlgeschlagen."
}

if ($Launch) {
    Write-Host "[$TargetAlias] Starte PLEX CINEMA..." -ForegroundColor Cyan
    & $adb -s $endpoint shell am start -n "com.plexcinema.tv/com.plexcinema.MainActivity"
}
