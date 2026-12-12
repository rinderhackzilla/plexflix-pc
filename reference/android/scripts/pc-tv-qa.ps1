param(
    [string]$EmulatorSerial = "emulator-5554",
    [string]$OutDir = "docs/testing/screenshots/emulator"
)

$ErrorActionPreference = "Stop"
$adb = "C:\Users\example-user\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$apk = "app\build\outputs\apk\debug\app-debug.apk"

if (-not (Test-Path $apk)) {
    throw "APK nicht gefunden: $apk. Bitte zuerst .\gradlew.bat :app:assembleDebug ausführen."
}

function Invoke-Adb([string[]]$AdbArgs) {
    & $adb -s $EmulatorSerial @AdbArgs
    if ($LASTEXITCODE -ne 0) {
        throw "ADB fehlgeschlagen (ExitCode=$LASTEXITCODE): adb -s $EmulatorSerial $($AdbArgs -join ' ')"
    }
}

$devices = & $adb devices
if (-not ($devices -match "$EmulatorSerial\s+device")) {
    throw "Emulator $EmulatorSerial nicht aktiv/bereit. Bitte 'Plexflix_TV_1080p' zuerst starten."
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Host "[1/5] Installiere $apk auf $EmulatorSerial..."
Invoke-Adb @("install", "-r", $apk) | Out-Null

Write-Host "[2/5] Starte Plexflix (Kaltstart + Splash)..."
Invoke-Adb @("shell", "am", "force-stop", "com.plexcinema.tv")
Invoke-Adb @("shell", "am", "start", "-W", "-n", "com.plexcinema.tv/com.plexcinema.MainActivity") | Out-Null
Start-Sleep -Seconds 4

function Capture-Screen([string]$fileName) {
    $path = Join-Path $OutDir $fileName
    & $adb -s $EmulatorSerial exec-out screencap -p > $path
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $path) -or ((Get-Item $path).Length -lt 1024)) {
        throw "Screenshot fehlgeschlagen oder leer: $path"
    }
    Write-Host "  -> Gespeichert: $path ($((Get-Item $path).Length) Bytes)"
}

Write-Host "[3/5] Erfasse Home- und Detailansicht..."
Capture-Screen "emu_home.png"

# DPAD_RIGHT auf 'Details' -> DPAD_CENTER öffnet MovieDetailScreen
Invoke-Adb @("shell", "input", "keyevent", "22")
Start-Sleep -Milliseconds 600
Invoke-Adb @("shell", "input", "keyevent", "23")
Start-Sleep -Seconds 1
Capture-Screen "emu_detail.png"

# Zurück zu Home
Invoke-Adb @("shell", "input", "keyevent", "4")
Start-Sleep -Seconds 1

Write-Host "[4/5] Durchlaufe Top-Navigation per D-Pad (Bibliothek, Suche, Einstellungen)..."
# DPAD_UP in Top-Bar -> DPAD_RIGHT auf Meine Bibliothek -> CENTER
Invoke-Adb @("shell", "input", "keyevent", "19")
Start-Sleep -Milliseconds 500
Invoke-Adb @("shell", "input", "keyevent", "22")
Start-Sleep -Milliseconds 500
Invoke-Adb @("shell", "input", "keyevent", "23")
Start-Sleep -Seconds 1
Capture-Screen "emu_library.png"

# DPAD_UP in Top-Bar -> 2x DPAD_RIGHT (Entdecken -> Suche) -> CENTER
Invoke-Adb @("shell", "input", "keyevent", "19")
Start-Sleep -Milliseconds 500
Invoke-Adb @("shell", "input", "keyevent", "22")
Start-Sleep -Milliseconds 400
Invoke-Adb @("shell", "input", "keyevent", "22")
Start-Sleep -Milliseconds 400
Invoke-Adb @("shell", "input", "keyevent", "23")
Start-Sleep -Seconds 1
Capture-Screen "emu_search.png"

# DPAD_UP in Top-Bar -> DPAD_RIGHT (Einstellungen) -> CENTER
Invoke-Adb @("shell", "input", "keyevent", "19")
Start-Sleep -Milliseconds 500
Invoke-Adb @("shell", "input", "keyevent", "22")
Start-Sleep -Milliseconds 400
Invoke-Adb @("shell", "input", "keyevent", "23")
Start-Sleep -Seconds 1
Capture-Screen "emu_settings.png"

Write-Host "[5/5] PC-Emulator-QA abgeschlossen ($OutDir)."
