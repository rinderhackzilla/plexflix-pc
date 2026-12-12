"""M4 performance spike: tables from spike/<variant>/ (m4.jsonl, spike-mem.jsonl, spike-xfade*.png).
usage: python spike-analyze.py SPIKE_DIR variant...   -> markdown on stdout, artefacts.json in SPIKE_DIR
"""
import json, os, statistics, sys, glob
import numpy as np
from PIL import Image

root, variants = sys.argv[1], sys.argv[2:]
LABELS = ["home-idle", "home-scroll", "slide-change", "slide-fast10", "sidebar-open-live8"]
OPAQUE = (slice(40, 380), slice(1100, 1900))      # stage rows 0..44 %, right of the hero text
FADE = (slice(580, 735), slice(400, 1900))        # mask 72 % .. 26 %, above the first row of cards


def load(v, name):
    p = os.path.join(root, v, name)
    return [json.loads(l) for l in open(p, encoding="utf-8")] if os.path.exists(p) else []


def med(xs):
    xs = [x for x in xs if x is not None]
    return statistics.median(xs) if xs else None


def f(x, d=0):
    return "–" if x is None else (f"{x:.{d}f}" if d else f"{round(x)}")


print("## Frametimes und Speicher je Fall (Median über 5 Läufe)\n")
print("| Fall | Variante | fps | p50 ms | p95 ms [min–max] | p99 ms | Jank % | GPU p50 / p95 ms | PSS MB | Grafik MB | Native MB |")
print("|---|---|---|---|---|---|---|---|---|---|---|")
for label in LABELS:
    for v in variants:
        rows = [r for r in load(v, "m4.jsonl") if r["label"] == label]
        if not rows:
            continue
        p95 = [r["p95"] for r in rows]
        print(f"| {label} | {v} | {f(med([r['fps'] for r in rows]), 1)} | {f(med([r['p50'] for r in rows]))} | "
              f"**{f(med(p95))}** [{min(p95)}–{max(p95)}] | {f(med([r['p99'] for r in rows]))} | {f(med([r['jankPct'] for r in rows]), 1)} | "
              f"{f(med([r['gpuMs50'] for r in rows]), 1)} / {f(med([r['gpuMs95'] for r in rows]), 1)} | "
              f"{f(med([r['pssKb'] for r in rows]) / 1024)} | {f(med([r['graphicsKb'] for r in rows]) / 1024)} | {f(med([r['nativeKb'] for r in rows]) / 1024)} |")

print("\n## Speicherverlauf (Kaltstart, Home, Rotation 7 s läuft)\n")
print("| Zeitpunkt | Variante | PSS MB | Grafik MB | GL mtrack MB | Native MB | HWUI-GPU-Cache MB | davon purgeable MB | Bild-Texturen | Render-Targets |")
print("|---|---|---|---|---|---|---|---|---|---|")
_src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "m0-chromatic-firetv.py"), encoding="utf-8").read()
_g = {}
exec(compile(_src.split("if __name__")[0], "drv", "exec"), _g)


def snapshots(v):
    """Memory snapshots with the GPU cache re-parsed from the raw gfxinfo dumps."""
    rows = load(v, "spike-mem.jsonl")
    p = os.path.join(root, v, "spike-gfxinfo.txt")
    if os.path.exists(p):
        for part in open(p, encoding="utf-8").read().split("\n===== ")[1:]:
            label = part.split(" t=")[0]
            for r in rows:
                if r["label"] == label:
                    r.update(_g["gpu_cache"](part))
    return rows


snaps = {v: snapshots(v) for v in variants}
order = [s["label"] for s in next((x for x in snaps.values() if x), [])]
for label in order:
    for v in variants:
        for s in snaps[v]:
            if s["label"] != label:
                continue
            rt = f"{s.get('rendertargetEntries', '–')} / {s.get('rendertargetMB', '–')} MB"
            print(f"| {label} (t={s['t']:.0f}s) | {v} | {f(s['pssKb'] / 1024)} | {f(s['graphicsKb'] / 1024)} | "
                  f"{f((s.get('glKb') or 0) / 1024)} | {f(s['nativeKb'] / 1024)} | {s.get('gpuCacheMB', '–')} | {s.get('gpuPurgeableMB', '–')} | {s.get('imageEntries', '–')} / {s.get('imageMB', '–')} MB | {rt} |")


def img(p):
    return np.asarray(Image.open(p).convert("RGB"), dtype=np.float64)


# Transition captures: in the opaque zone the stage is exactly a*from + (1-a)*to for every variant.
print("\n## Übergangsaufnahmen (Deckung im deckenden Bühnenbereich)\n")
print("| Variante | Aufnahmen im Übergang | Gewicht a (vom alten Bild) | Restfehler RMS (8 bit) | max. Restfehler | Helligkeit Mitte vs. Mischung (Δ Mittelwert) |")
print("|---|---|---|---|---|---|")
art = {}
for v in variants:
    res = []
    for mid in sorted(glob.glob(os.path.join(root, v, "spike-xfade*-mid.png"))):
        F, M, T = (img(mid.replace("-mid", k)) for k in ("-from", "-mid", "-to"))
        fo, mo, to = F[OPAQUE], M[OPAQUE], T[OPAQUE]
        d = (fo - to).ravel()
        if np.abs(d).mean() < 8:
            continue  # same slide before and after (no change happened)
        a = float(np.clip(np.dot(mo.ravel() - to.ravel(), d) / np.dot(d, d), 0, 1))
        if not 0.03 < a < 0.97:
            continue
        r = mo - (a * fo + (1 - a) * to)
        res.append({"file": os.path.basename(mid), "a": round(a, 3), "rms": float(np.sqrt((r ** 2).mean())),
                    "max": float(np.abs(r).max()), "meanDelta": float(r.mean())})
    art[v] = res
    if res:
        print(f"| {v} | {len(res)} | {', '.join(str(x['a']) for x in res)} | {statistics.median(x['rms'] for x in res):.2f} | "
              f"{max(x['max'] for x in res):.0f} | {statistics.median(x['meanDelta'] for x in res):+.2f} |")
    else:
        print(f"| {v} | 0 | – | – | – | – |")

# Rest frames of the same slide across variants (matched in the opaque zone), compared in the fade zone.
print("\n## Ruhebild gegen M4-Referenz (gleiches Slide, Abgleich über den deckenden Bereich)\n")
print("| Variante | Paare | deckend: MAE | Verlaufszone: MAE | Verlaufszone: max | Verlaufszone: Δ Helligkeit |")
print("|---|---|---|---|---|---|")
ref = variants[0]
refs = [img(p) for p in sorted(glob.glob(os.path.join(root, ref, "spike-xfade*-to.png")))]
for v in variants[1:]:
    pairs = []
    for p in sorted(glob.glob(os.path.join(root, v, "spike-xfade*-to.png"))):
        X = img(p)
        best = min(refs, key=lambda R: np.abs(R[OPAQUE] - X[OPAQUE]).mean())
        mo = np.abs(best[OPAQUE] - X[OPAQUE]).mean()
        if mo > 3:
            continue
        dz = X[FADE] - best[FADE]
        pairs.append((mo, np.abs(dz).mean(), np.abs(dz).max(), dz.mean()))
    if pairs:
        print(f"| {v} | {len(pairs)} | {statistics.median(p[0] for p in pairs):.2f} | {statistics.median(p[1] for p in pairs):.2f} | "
              f"{max(p[2] for p in pairs):.0f} | {statistics.median(p[3] for p in pairs):+.2f} |")
    else:
        print(f"| {v} | 0 | – | – | – | – |")
json.dump(art, open(os.path.join(root, "artefacts.json"), "w"), indent=1)
