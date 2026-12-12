param([int]$Port = 8765)

$protoDir = $PSScriptRoot
Write-Host "Starte PLEX CINEMA M2 Design-Prototyp unter http://localhost:$Port ..." -ForegroundColor Cyan
Write-Host "Zum Beenden Strg+C druecken." -ForegroundColor Yellow

Start-Process "http://localhost:$Port/index.html"
python -m http.server $Port --directory $protoDir
