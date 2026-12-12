[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$gradlew = Join-Path $repoRoot "gradlew.bat"

if (-not (Test-Path $gradlew)) {
    throw "gradlew.bat nicht gefunden unter: $gradlew"
}

Push-Location $repoRoot
try {
    Write-Host "Starte Unit-Tests & Debug-APK-Build..." -ForegroundColor Cyan
    & $gradlew :core:common:test :domain:test :data:testDebugUnitTest :app:assembleDebug
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle-Build fehlgeschlagen (ExitCode=$LASTEXITCODE)."
    }
    $apk = Join-Path $repoRoot "app\build\outputs\apk\debug\app-debug.apk"
    if (Test-Path $apk) {
        $sizeMb = [math]::Round((Get-Item $apk).Length / 1MB, 2)
        Write-Host "BUILD ERFOLGREICH: $apk ($sizeMb MB)" -ForegroundColor Green
    } else {
        throw "APK nicht gefunden nach Build: $apk"
    }
} finally {
    Pop-Location
}
