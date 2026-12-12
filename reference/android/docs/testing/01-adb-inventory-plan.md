# ADB-Hardwareinventur-Plan (Nicht-invasiv)

**Stand:** 2026-11-27 | **Skript:** [scripts/adb-inventory.ps1](../../scripts/adb-inventory.ps1)

---

## 1. Ziel & Leitplanken

Alle drei Testgeräte werden eindeutig identifiziert und unter festen Aliasen inventarisiert:
- **`FIRETV_4K_01`** (Amazon Fire TV Stick 4K, TV-Lautsprecher)
- **`FIRETV_4K_02`** (Amazon Fire TV Stick 4K, TV-Lautsprecher)
- **`FIRETV_4K_MAX`** (Amazon Fire TV Stick 4K Max, Amazon Home Theater: 2 × Echo Studio Stereopaar)

**Nicht-invasiv:** Das Inventur-Skript führt ausschließlich lesende `adb shell getprop`, `wm`, `cat /proc/meminfo` und `dumpsys`-Abfragen aus. Es werden **keine** Einstellungen auf den Fire-TV-Sticks verändert und **keine** APKs installiert.

---

## 2. Vorbereitung auf jedem der 3 Fire-TV-Geräte (einmalig)

1. Auf dem Fire TV: **Einstellungen → Mein Fire TV → Info**.
2. Auf dem obersten Gerätenamen **7× die Auswahl-/Enter-Taste** der Fernbedienung drücken (*„Sie sind jetzt Entwickler“*).
3. **1× Zurück** → **Entwickleroptionen** → **ADB-Debugging = EIN**.
4. Unter **Einstellungen → Mein Fire TV → Info → Netzwerk** die **IPv4-Adresse** notieren.
5. Beim ersten `adb connect` auf dem Fernseher den **RSA-Dialog dauerhaft zulassen**.

---

## 3. Ausführung vom Windows-PC

```powershell
Set-Location "X:\workspace\Plexflix"

# Variante A: Alle 3 IPs direkt übergeben
.\scripts\adb-inventory.ps1 `
  -FireTv4k01Ip "192.168.250.101" `
  -FireTv4k02Ip "192.168.250.102" `
  -FireTv4kMaxIp "192.168.250.103"

# Variante B: Nur ein einzelnes Gerät testen
.\scripts\adb-inventory.ps1 -FireTv4kMaxIp "192.168.250.103"

# Variante C: Ohne Parameter (fragt die IPs interaktiv ab; leere Eingabe überspringt Gerät)
.\scripts\adb-inventory.ps1
```

## 4. Erzeugte Ausgaben

Das Skript legt unter `docs/testing/inventory/` folgende Berichte ab:
- `FIRETV_4K_01.md` & `FIRETV_4K_01.json`
- `FIRETV_4K_02.md` & `FIRETV_4K_02.json`
- `FIRETV_4K_MAX.md` & `FIRETV_4K_MAX.json`
- `INVENTORY_SUMMARY.md` (kompakte Vergleichstabelle für die Aktualisierung von `03-hardware-device-matrix.md` und `ADR-013`).
