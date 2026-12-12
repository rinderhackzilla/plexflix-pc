<#
.SYNOPSIS
    Read-only Ermittlung geeigneter Plex-Testmedien für M6.2 Hardwaretests (HW-1 TrueHD, HW-2 PGS, HW-3 VobSub).
.DESCRIPTION
    Liest den Plex-Token ausschließlich aus $env:PLEX_TOKEN (niemals gespeichert oder ausgegeben),
    nutzt nur lesende GET-Anfragen an den lokalen Plex Media Server (Standard: http://192.168.250.69:32400)
    und wertet ausschließlich echte Plex-Stream-Metadaten (Media/Part/Stream) aus.
#>
[CmdletBinding()]
param(
    [string]$ServerBaseUrl = "http://192.168.250.69:32400",
    [int]$MaxResultsPerCategory = 5,
    [int]$BatchSize = 40
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

# 1. Token-Prüfung (fail-fast, Token niemals ausgeben oder speichern)
$token = if ($null -ne $env:PLEX_TOKEN) { $env:PLEX_TOKEN.Trim() } else { "" }
if ([string]::IsNullOrWhiteSpace($token)) {
    Write-Error "Fehler: Umgebungsvariable PLEX_TOKEN ist nicht gesetzt oder leer. Bitte zuerst setzen: `$env:PLEX_TOKEN = '<DEIN_PLEX_TOKEN>'"
    exit 1
}

$cleanBase = $ServerBaseUrl.TrimEnd("/")
$headers = @{
    "X-Plex-Token" = $token
    "Accept"       = "application/json"
}

function Invoke-PlexGet {
    param([string]$PathAndQuery)
    $uri = "$cleanBase$PathAndQuery"
    try {
        return Invoke-RestMethod -Method Get -Uri $uri -Headers $headers -TimeoutSec 20
    } catch {
        $status = $null
        if ($_.Exception.Response -and $_.Exception.Response.StatusCode) {
            $status = [int]$_.Exception.Response.StatusCode
        }
        if ($status -eq 401 -or $status -eq 403) {
            throw "Plex Media Server lehnte den Zugriff ab (HTTP $status). Bitte prüfe `$env:PLEX_TOKEN."
        }
        throw "Plex-Abfrage fehlgeschlagen ($PathAndQuery): $($_.Exception.Message)"
    }
}

function Get-Prop {
    param($Obj, [string]$Name, $Default = $null)
    if ($null -eq $Obj) { return $Default }
    $prop = $Obj.PSObject.Properties[$Name]
    if ($null -ne $prop -and $null -ne $prop.Value) { return $prop.Value }
    return $Default
}

function Get-FireTvSuitabilityScore {
    param(
        [string]$Category,
        [string]$MediaType,
        [string]$VideoCodec,
        [string]$VideoRes,
        [string]$PrimaryAudioCodec,
        [string]$LanguageCode,
        [bool]$IsEmbedded,
        [bool]$IsDefaultOrSelected
    )
    $score = 0
    if ($MediaType -eq "movie") { $score += 30 } else { $score += 10 }
    if ($VideoCodec -match "^(h264|avc|hevc|h265)$") { $score += 25 }
    if ($VideoRes -match "^(1080|4k|2160)$") { $score += 10 }
    if ($IsEmbedded) { $score += 20 }
    if ($LanguageCode -match "^(ger|deu|de)$") { $score += 15 }
    elseif ($LanguageCode -match "^(eng|en)$") { $score += 12 }

    if ($Category -eq "HW-1 TrueHD") {
        if ($IsDefaultOrSelected) { $score += 15 }
    } else {
        # Für PGS/VobSub-Tests sind nativ spielbare Audio-Codecs ideal (kein Audio-Störfaktor)
        if ($PrimaryAudioCodec -match "^(aac|ac3|eac3)$") { $score += 15 }
    }
    return $score
}

Write-Host "Prüfe Bibliotheken auf $cleanBase (nur lesend) ..." -ForegroundColor Cyan
$secResp = Invoke-PlexGet -PathAndQuery "/library/sections"
$directories = @(Get-Prop (Get-Prop $secResp "MediaContainer") "Directory" @())
$videoSections = @($directories | Where-Object { (Get-Prop $_ "type") -in @("movie", "show") })

if ($videoSections.Count -eq 0) {
    Write-Warning "Keine Film- oder Serien-Bibliotheken auf dem Plex Media Server gefunden."
    exit 0
}

$trueHdHits = [System.Collections.Generic.List[object]]::new()
$pgsHits    = [System.Collections.Generic.List[object]]::new()
$vobSubHits = [System.Collections.Generic.List[object]]::new()

foreach ($sec in $videoSections) {
    $secKey   = [string](Get-Prop $sec "key")
    $secTitle = [string](Get-Prop $sec "title")
    $secType  = [string](Get-Prop $sec "type")
    $plexType = if ($secType -eq "show") { 4 } else { 1 } # 1 = Movie, 4 = Episode

    Write-Host "  Scanne Bibliothek '$secTitle' (Typ: $secType) ..." -ForegroundColor DarkGray
    $listResp = Invoke-PlexGet -PathAndQuery "/library/sections/$secKey/all?type=$plexType"
    $items = @(Get-Prop (Get-Prop $listResp "MediaContainer") "Metadata" @())
    if ($items.Count -eq 0) { continue }

    for ($offset = 0; $offset -lt $items.Count; $offset += $BatchSize) {
        $end = [Math]::Min($offset + $BatchSize - 1, $items.Count - 1)
        $batchKeys = @($items[$offset..$end] | ForEach-Object { [string](Get-Prop $_ "ratingKey") } | Where-Object { $_ })
        if ($batchKeys.Count -eq 0) { continue }

        $detailResp = Invoke-PlexGet -PathAndQuery ("/library/metadata/" + ($batchKeys -join ","))
        $detailedItems = @(Get-Prop (Get-Prop $detailResp "MediaContainer") "Metadata" @())

        foreach ($item in $detailedItems) {
            $rk = [string](Get-Prop $item "ratingKey")
            $rawTitle = [string](Get-Prop $item "title")
            $gpTitle = [string](Get-Prop $item "grandparentTitle")
            $pIdx = Get-Prop $item "parentIndex"
            $eIdx = Get-Prop $item "index"
            $displayTitle = if ($gpTitle -and $null -ne $pIdx -and $null -ne $eIdx) {
                "{0} - S{1:D2}E{2:D2} ({3})" -f $gpTitle, [int]$pIdx, [int]$eIdx, $rawTitle
            } else {
                $rawTitle
            }
            $year = Get-Prop $item "year" "-"
            $itemType = [string](Get-Prop $item "type")

            $medias = @(Get-Prop $item "Media" @())
            foreach ($media in $medias) {
                $vCodec = [string](Get-Prop $media "videoCodec" "-")
                $vRes   = [string](Get-Prop $media "videoResolution" "-")
                $primaryAudio = [string](Get-Prop $media "audioCodec" "-")
                $primaryCh    = Get-Prop $media "audioChannels" "-"

                $parts = @(Get-Prop $media "Part" @())
                foreach ($part in $parts) {
                    $streams = @(Get-Prop $part "Stream" @())
                    $audioStreams = @($streams | Where-Object { [int](Get-Prop $_ "streamType" 0) -eq 2 })
                    $otherAudioSummary = ($audioStreams | ForEach-Object {
                        $ac = [string](Get-Prop $_ "codec" "?")
                        $ach = Get-Prop $_ "channels" "?"
                        $al = [string](Get-Prop $_ "languageCode" (Get-Prop $_ "language" "?"))
                        "$ac/$ach/$al"
                    }) -join ", "

                    foreach ($st in $streams) {
                        $stType = [int](Get-Prop $st "streamType" 0)
                        $stCodec = ([string](Get-Prop $st "codec" "")).ToLowerInvariant()
                        $stId = [string](Get-Prop $st "id" "-")
                        $stLang = [string](Get-Prop $st "language" (Get-Prop $st "languageCode" "Unbekannt"))
                        $stLangCode = ([string](Get-Prop $st "languageCode" "")).ToLowerInvariant()
                        $stKey = [string](Get-Prop $st "key" "")
                        $isEmbedded = [string]::IsNullOrWhiteSpace($stKey)
                        $originLabel = if ($isEmbedded) { "Eingebettet" } else { "Extern (Sidecar)" }
                        $isDef = ([bool](Get-Prop $st "default" $false)) -or ([bool](Get-Prop $st "selected" $false))

                        # HW-1: TrueHD Audio (streamType = 2)
                        if ($stType -eq 2 -and $stCodec -match "^(truehd|mlp)$") {
                            $ch = Get-Prop $st "channels" $primaryCh
                            $score = Get-FireTvSuitabilityScore -Category "HW-1 TrueHD" -MediaType $itemType `
                                -VideoCodec $vCodec -VideoRes $vRes -PrimaryAudioCodec $primaryAudio `
                                -LanguageCode $stLangCode -IsEmbedded $true -IsDefaultOrSelected $isDef
                            $trueHdHits.Add([pscustomobject]@{
                                Test         = "HW-1 TrueHD"
                                Score        = $score
                                Titel        = $displayTitle
                                Jahr         = $year
                                Bibliothek   = $secTitle
                                RatingKey    = $rk
                                Video        = "$vCodec ($vRes)"
                                Audio        = "$stCodec (${ch}ch) | Alle: $otherAudioSummary"
                                Untertitel   = "-"
                                StreamId     = $stId
                                Sprache      = $stLang
                                Herkunft     = "Eingebettet"
                            })
                        }

                        # HW-2: Eingebettete PGS-Untertitel (streamType = 3)
                        if ($stType -eq 3 -and $stCodec -match "^(pgs|hdmv_pgs_subtitle)$" -and $isEmbedded) {
                            $score = Get-FireTvSuitabilityScore -Category "HW-2 PGS" -MediaType $itemType `
                                -VideoCodec $vCodec -VideoRes $vRes -PrimaryAudioCodec $primaryAudio `
                                -LanguageCode $stLangCode -IsEmbedded $isEmbedded -IsDefaultOrSelected $isDef
                            $pgsHits.Add([pscustomobject]@{
                                Test         = "HW-2 PGS"
                                Score        = $score
                                Titel        = $displayTitle
                                Jahr         = $year
                                Bibliothek   = $secTitle
                                RatingKey    = $rk
                                Video        = "$vCodec ($vRes)"
                                Audio        = "$primaryAudio (${primaryCh}ch)"
                                Untertitel   = $stCodec
                                StreamId     = $stId
                                Sprache      = $stLang
                                Herkunft     = $originLabel
                            })
                        }

                        # HW-3: Eingebettete VobSub-Untertitel (streamType = 3)
                        if ($stType -eq 3 -and $stCodec -match "^(vobsub|dvd_subtitle)$" -and $isEmbedded) {
                            $score = Get-FireTvSuitabilityScore -Category "HW-3 VobSub" -MediaType $itemType `
                                -VideoCodec $vCodec -VideoRes $vRes -PrimaryAudioCodec $primaryAudio `
                                -LanguageCode $stLangCode -IsEmbedded $isEmbedded -IsDefaultOrSelected $isDef
                            $vobSubHits.Add([pscustomobject]@{
                                Test         = "HW-3 VobSub"
                                Score        = $score
                                Titel        = $displayTitle
                                Jahr         = $year
                                Bibliothek   = $secTitle
                                RatingKey    = $rk
                                Video        = "$vCodec ($vRes)"
                                Audio        = "$primaryAudio (${primaryCh}ch)"
                                Untertitel   = $stCodec
                                StreamId     = $stId
                                Sprache      = $stLang
                                Herkunft     = $originLabel
                            })
                        }
                    }
                }
            }
        }
    }
}

function Show-CategoryResults {
    param(
        [string]$Heading,
        [System.Collections.Generic.List[object]]$Hits
    )
    Write-Host ""
    Write-Host "=== $Heading (Treffer gesamt: $($Hits.Count)) ===" -ForegroundColor Yellow
    if ($Hits.Count -eq 0) {
        Write-Host "Kein passendes Medium in den durchsuchten Plex-Bibliotheken gefunden." -ForegroundColor Red
        return
    }
    # Pro RatingKey den besten Stream anzeigen, nach Eignung (Score) absteigend sortiert
    $top = $Hits |
        Sort-Object -Property @{ Expression = "Score"; Descending = $true }, @{ Expression = "Titel"; Ascending = $true } |
        Group-Object -Property RatingKey |
        ForEach-Object { $_.Group[0] } |
        Select-Object -First $MaxResultsPerCategory

    $top | Select-Object Score, Titel, Jahr, Bibliothek, RatingKey, Video, Audio, Untertitel, StreamId, Sprache, Herkunft |
        Format-Table -AutoSize
}

Show-CategoryResults -Heading "HW-1 · TrueHD-Audio" -Hits $trueHdHits
Show-CategoryResults -Heading "HW-2 · Eingebettete PGS-Untertitel" -Hits $pgsHits
Show-CategoryResults -Heading "HW-3 · Eingebettete VobSub-Untertitel" -Hits $vobSubHits
